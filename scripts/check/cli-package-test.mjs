// 配布する CLI（output/cli の tgz）を空のプロジェクトにインストールし、Paperloom 本体のソースなしで動くことを確かめる。
// テスト（vitest）はソースを直接使うので、まとめ忘れたファイルや、本体のフォルダにあるファイルへの依存に気づけない。
//
// 使い方：npm run pack:cli && npm run cli-package-test -- [--fonts <フォルダ>]
//   --fonts <フォルダ>  Java が使う書体（TTF）。既定は環境変数 PAPERLOOM_FONTS、なければ fonts
// 前もって必要なもの：Java 21、Chrome、poppler。playwright-core を npm から取得する
// 終了コード：期待どおりでないものがあれば 1。引数の誤りは 2
import { spawn, spawnSync } from 'node:child_process';
import { once } from 'node:events';
import { cp, mkdir, mkdtemp, readdir, readFile, rm, symlink, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { delimiter, dirname, join } from 'node:path';
import { parseCommandArguments, runCommand } from '../../packages/cli/src/lib/arguments.mjs';
import { launchChrome } from '../../packages/cli/src/lib/chrome.mjs';
import { installCli } from '../lib/cli-install.mjs';
import { fontDirectoryOf } from '../lib/java-library.mjs';
import { FORMS_DIRECTORY } from '../lib/sample-app.mjs';

const USAGE = '使い方：npm run cli-package-test -- [--fonts <フォルダ>]';
/** ラベルと、内容が流れる帳票（期待値ファイルのあるもの）。 */
const FORM_IDS = ['itemLabel', 'salesLedger'];
const DATA = 'forms/data/item-label-batch.json';

/** @typedef {{ status: number | null, json: any, stderr: string }} CommandResult */

/** 空のプロジェクトと、その中での CLI の動かし方。 */
class Project {
  /** @type {string[]} 期待どおりでなかったもの */
  failures = [];

  /**
   * @param {string} directory プロジェクトのフォルダ
   * @param {string} fonts 書体のフォルダ
   */
  constructor(directory, fonts) {
    this.directory = directory;
    this.fonts = fonts;
    this.cli = join(directory, 'node_modules/@paperloom/cli');
  }

  /** @param {string} path プロジェクトからの相対パス */
  pathOf(path) {
    return join(this.directory, path);
  }

  /**
   * @param {string} path 書き出すファイル
   * @param {unknown} value JSON にする値
   */
  async write(path, value) {
    await writeFile(this.pathOf(path), `${JSON.stringify(value, null, 2)}\n`);
  }

  /** @returns {Record<string, string | undefined>} 打った場所を CLI が取り違えないよう、npm run の印を除いた環境変数 */
  get environment() {
    return { ...process.env, INIT_CWD: undefined, PAPERLOOM_FONTS: undefined };
  }

  /**
   * @param {readonly string[]} args CLI の引数
   * @param {Record<string, string>} [env] 足す環境変数
   * @returns {CommandResult}
   */
  run(args, env = {}) {
    const result = spawnSync(process.execPath, [this.command, ...args, '--json'], {
      cwd: this.directory,
      env: { ...this.environment, ...env },
      encoding: 'utf8',
      maxBuffer: 64 * 1024 * 1024,
    });
    return { status: result.status, json: jsonOf(result.stdout), stderr: result.stderr };
  }

  /** @returns {string} */
  get command() {
    return join(this.cli, 'dist/paperloom.mjs');
  }

  /**
   * CLI を動かし、終了コードと結果を確かめる。
   *
   * @param {string} title 確かめること
   * @param {number} status 期待する終了コード
   * @param {readonly string[]} args CLI の引数
   * @param {{ env?: Record<string, string>, verify?: (json: any) => boolean }} [options] 足す環境変数と、結果の JSON の確かめ方
   */
  expect(title, status, args, { env, verify = () => true } = {}) {
    const result = this.run(args, env);
    const isOk =
      result.status === status && result.json?.exitCode === status && verify(result.json);
    this.report(title, isOk, `終了コード ${result.status}（期待 ${status}）\n${result.stderr}`);
  }

  /**
   * @param {string} title 確かめること
   * @param {boolean} isOk 期待どおりか
   * @param {string} detail 期待どおりでないときの説明
   */
  report(title, isOk, detail) {
    console.log(`${isOk ? 'OK' : 'NG'}   ${title}`);
    if (isOk) return;
    this.failures.push(title);
    console.log(detail.replace(/^/gm, '       '));
  }
}

/** @param {string} text */
function jsonOf(text) {
  try {
    return JSON.parse(text);
  } catch {
    return undefined;
  }
}

/**
 * 作例の一部を帳票に使う、空のプロジェクトを作って CLI をインストールする。
 *
 * @param {string} directory プロジェクトのフォルダ
 * @param {string} fonts 書体のフォルダ
 * @returns {Promise<Project>}
 */
async function createProject(directory, fonts) {
  const project = new Project(directory, fonts);
  await installCli(directory, 'cli-package-test');
  await mkdir(project.pathOf('forms'));
  for (const name of ['definitions', 'data', 'images', 'tests']) {
    await cp(join(FORMS_DIRECTORY, name), project.pathOf(`forms/${name}`), { recursive: true });
  }
  const catalog = JSON.parse(await readFile(join(FORMS_DIRECTORY, 'catalog.json'), 'utf8'));
  const forms = catalog.forms.filter((/** @type {{ id: string }} */ { id }) =>
    FORM_IDS.includes(id),
  );
  await project.write('forms/catalog.json', { ...catalog, forms });
  await project.write('paperloom.config.json', configOf(fonts));
  await project.write('browser.config.json', {
    ...{ catalog: 'forms/catalog.json', output: 'output/browser', renderers: ['browser'] },
  });
  return project;
}

/** @param {string} fonts 書体のフォルダ */
function configOf(fonts) {
  const directories = {
    tests: 'forms/tests',
    baselines: 'forms/approved',
    output: 'output/verify',
  };
  return { catalog: 'forms/catalog.json', ...directories, fonts };
}

/**
 * @param {string} step 検査の種類
 * @param {string} status 期待する結果
 */
const stepIs = (step, status) => (/** @type {any} */ json) =>
  json.steps.find((/** @type {any} */ item) => item.step === step)?.status === status;

/** @param {Project} project 描けなかった部品のある帳票を、合格にしないこと */
async function checkMissingImage(project) {
  await project.write('missing-image.json', {
    ...{ formatVersion: 1, id: 'missingImage', version: 1, title: '画像がない帳票' },
    ...{ paper: { widthMm: 60, heightMm: 40, marginMm: 2 }, pagination: { mode: 'single' } },
    inputs: { values: {} },
    body: {
      type: 'box',
      children: [
        {
          type: 'image',
          src: 'images/no-such-file.png',
          xMm: 0,
          yMm: 0,
          widthMm: 20,
          heightMm: 10,
        },
      ],
    },
  });
  await project.write('missing-image-data.json', { values: {} });
  project.expect(
    'render が、画像を読み込めない帳票を不合格にする',
    1,
    ['render', 'missing-image.json', 'missing-image-data.json'],
    { verify: ({ steps }) => steps[0].results[0].reason.includes('render.asset_missing') },
  );
}

/** @param {Project} project 検査がそろっているときの、描画・承認・比較 */
async function checkCommands(project) {
  project.expect('doctor が、必要なものがそろっていると判定する', 0, ['doctor']);
  project.expect('validate が合格する', 0, ['validate', '--lint']);
  project.expect('承認していない描画結果は、verify で不合格にする', 1, ['verify'], {
    verify: (json) =>
      stepIs('render', 'passed')(json) &&
      stepIs('test', 'passed')(json) &&
      stepIs('diff', 'failed')(json),
  });
  project.expect('approve で承認する', 0, ['approve', '--all']);
  project.expect('承認した後の verify が合格する', 0, ['verify'], {
    verify: (json) => json.steps.every((/** @type {any} */ { counts }) => counts.total > 0),
  });
  const folders = ['--baseline', 'forms/approved', '--candidate', 'output/verify'];
  project.expect('diff が、同じ描画結果を合格にする', 0, ['diff', ...folders]);
  const direct = ['forms/definitions/item-label-v2.json', DATA, '--fonts', project.fonts];
  project.expect('render で、帳票定義と印字データを直接描く', 0, ['render', ...direct]);
  await checkMissingImage(project);
  project.expect('sample-test が、作った試験データを描いて合格する', 0, [
    ...['sample-test', '--only', 'itemLabel-v2'],
  ]);
  project.expect('ブラウザだけの設定で描く', 0, [
    ...['render', '--config', 'browser.config.json', '--only', 'itemLabel'],
  ]);
}

/**
 * 説明書のとおりに、npm のスクリプトと同梱の手順書を使えるか。
 *
 * @param {Project} project
 */
async function checkSkill(project) {
  const script = spawnSync('npm run --silent paperloom -- validate --json', {
    ...{ cwd: project.directory, env: project.environment, shell: true, encoding: 'utf8' },
  });
  const isOk = script.status === 0 && jsonOf(script.stdout)?.ok === true;
  project.report('npm run paperloom で動かせる', isOk, `${script.stdout}\n${script.stderr}`);
  const skill = project.pathOf('.agents/skills/paperloom-form-authoring');
  await cp(join(project.cli, 'dist/skills/paperloom-form-authoring'), skill, { recursive: true });
  const template = join(skill, 'templates/label-single.json');
  const validator = spawnSync(process.execPath, [join(skill, 'scripts/validate.mjs'), template], {
    encoding: 'utf8',
  });
  const text = await readFile(join(skill, 'SKILL.md'), 'utf8');
  const isUsable = validator.status === 0 && text.includes('name: paperloom-form-authoring');
  project.report('同梱の手順書を写して使える', isUsable, validator.stderr);
}

/** @param {Project} project 誤りのあるときの終了コード */
async function checkFailures(project) {
  const original = await readFile(project.pathOf(DATA), 'utf8');
  const records = JSON.parse(original);
  records[0].values.tagNumber = 'TAG-000000-000';
  await project.write(DATA, records);
  project.expect(
    '印字データが変わると、期待値の検査と比較が不合格になる',
    1,
    [...['verify', '--only', 'itemLabel-v2-batch']],
    { verify: (json) => stepIs('test', 'failed')(json) && stepIs('diff', 'failed')(json) },
  );
  await writeFile(project.pathOf(DATA), '[{}]');
  project.expect(
    '印字データの誤りで描けない組を、合格に数えない',
    1,
    [...['verify', '--only', 'itemLabel-v2-batch']],
    { verify: (json) => stepIs('render', 'notRun')(json) && stepIs('diff', 'notRun')(json) },
  );
  await writeFile(project.pathOf(DATA), original);

  await project.write('empty.json', { catalog: 'forms/none.json' });
  project.expect('帳票の一覧がなければ 2', 2, ['verify', '--config', 'empty.json']);
  project.expect('対象が0件なら 2', 2, ['verify', '--only', 'nothing']);
  project.expect('知らないオプションは 2', 2, ['render', '--unknown']);
}

/** @param {Project} project 必要なものが足りないときの終了コード */
async function checkMissingDependencies(project) {
  const notRun = (/** @type {any} */ json) =>
    stepIs('validate', 'passed')(json) && stepIs('render', 'notRun')(json);
  project.expect('Chrome がなければ、描かずに 3', 3, ['verify'], {
    env: { CHROME_PATH: project.pathOf('no-chrome') },
    verify: notRun,
  });
  await mkdir(project.pathOf('no-fonts'));
  const fonts = ['--fonts', 'no-fonts'];
  project.expect('書体がなければ、描かずに 3', 3, ['verify', ...fonts], { verify: notRun });
  project.expect('doctor が、足りない書体を知らせる', 3, ['doctor', ...fonts], {
    verify: (json) =>
      json.checks.some(
        (/** @type {any} */ { ok, remedy }) => !ok && remedy.includes('download-fonts.sh'),
      ),
  });
  if (process.platform !== 'win32') {
    const bin = await pathWithoutJava(project.pathOf('bin'));
    project.expect('Java がなければ 3', 3, ['doctor'], {
      env: { PATH: bin },
      verify: (json) =>
        json.checks.some((/** @type {any} */ { name, ok }) => name === 'Java' && !ok),
    });
  }
  const java = join(project.cli, 'dist/java');
  const [jar = ''] = (await readdir(java)).filter((name) => name.startsWith('paperloom-pdfbox'));
  await writeFile(join(java, jar), 'broken');
  project.expect('JAR が壊れていれば 3', 3, ['verify'], { verify: notRun });
}

/**
 * Java だけを見つからなくする。ほかの必要なコマンドは、リンクを置いて使えるようにする。
 *
 * @param {string} directory リンクを置くフォルダ
 * @returns {Promise<string>} PATH の値
 */
async function pathWithoutJava(directory) {
  await mkdir(directory);
  for (const command of ['pdftoppm', 'pdfinfo']) {
    const found = spawnSync('which', [command], { encoding: 'utf8' }).stdout.trim();
    await symlink(found, join(directory, command));
  }
  return [directory, dirname(process.execPath)].join(delimiter);
}

/** @param {Project} project preview が、画面と帳票を返し、保存を知らせるか */
async function checkPreview(project) {
  const child = spawn(process.execPath, [project.command, 'preview', 'forms', '--port', '5187'], {
    cwd: project.directory,
    env: project.environment,
    stdio: ['ignore', 'pipe', 'inherit'],
  });
  try {
    await once(child.stdout, 'data', { signal: AbortSignal.timeout(20_000) });
    const base = 'http://127.0.0.1:5187';
    const page = await (await fetch(base)).text();
    const list = /** @type {any} */ (await (await fetch(`${base}/__preview/files`)).json());
    const script = /src="([^"]+\.js)"/.exec(page)?.[1] ?? '/none';
    const isOk = list.files.includes('catalog.json') && (await fetch(`${base}${script}`)).ok;
    project.report('preview が、画面と帳票の一覧を返す', isOk, page);
    await checkPreviewPrint(project, base);
    const events = await fetch(`${base}/__preview/events`, { signal: AbortSignal.timeout(20_000) });
    const reader = events.body?.getReader();
    await reader?.read();
    await project.write('forms/data/new.json', {});
    const { value } = (await reader?.read()) ?? {};
    const text = new TextDecoder().decode(value);
    project.report('preview が、保存したファイルを知らせる', text.includes('new.json'), text);
    await reader?.cancel();
  } finally {
    child.kill();
  }
}

/**
 * 画面を印刷したときに、補助線や一覧を含めず、帳票だけを出すか。
 *
 * @param {Project} project
 * @param {string} base プレビューの URL
 */
async function checkPreviewPrint(project, base) {
  const browser = await launchChrome();
  try {
    const page = await browser.newPage();
    await page.goto(base);
    await page.locator('.file-list input[type=checkbox]').first().check();
    await page.locator('.overlay__box').first().waitFor();
    await page.emulateMedia({ media: 'print' });
    // innerText は、印刷で隠した要素の文字を含まない。
    const printed = await page.locator('body').innerText();
    const form = await page.locator('.pl-document').innerText();
    const isOk = form.trim() !== '' && printed.trim() === form.trim();
    const isOverlayHidden = !(await page.locator('.overlay').isVisible());
    project.report('preview の画面を印刷すると、帳票だけを出す', isOk && isOverlayHidden, printed);
  } finally {
    await browser.close();
  }
}

await runCommand(USAGE, async () => {
  const options = /** @type {const} */ ({ fonts: { type: 'string' } });
  const { values } = parseCommandArguments(process.argv.slice(2), options, 0);
  const directory = await mkdtemp(join(tmpdir(), 'paperloom-cli-'));
  try {
    const project = await createProject(directory, fontDirectoryOf(values.fonts));
    await checkCommands(project);
    await checkSkill(project);
    await checkFailures(project);
    await checkPreview(project);
    // JAR を壊すので最後に行う。
    await checkMissingDependencies(project);
    console.log(`\n期待どおりでないもの：${project.failures.length} 件`);
    return project.failures.length === 0 ? 0 : 1;
  } finally {
    await rm(directory, { recursive: true, force: true });
  }
});
