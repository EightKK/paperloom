// 同じ帳票定義と印字データを、ブラウザ（@paperloom/vue を Chrome で印刷）と Java（packages/pdfbox）で
// PDF にして、ページ数と見た目を突き合わせる。2つの描き方が同じ結果になることの確認（開発標準 13章）。
//
// 使い方：npm run build && npm run compare-renderers -- [オプション]
//   --fonts <フォルダ>     Java が使う書体（TTF）。既定は環境変数 PAPERLOOM_FONTS、なければ fonts
//   --only <帳票の id>     その帳票（の、すべての版）だけを確かめる（何度でも指定できる）。帳票の一覧にない id や、
//                         試し刷りのデータのない帳票を指定したら、何も比べずに失敗にする
//   --representative      代表帳票（lib/compare-cases.mjs の REPRESENTATIVE_FORM_IDS）を確かめる。--only と一緒に書くと両方
//   --threshold <%>       ページごとの違う画素の割合の上限（既定 1）。超えたら失敗にする。
//                         書体の描き方やバーコードの細い線の違いは、ぼかしてから数えるので含まない
//   --out <フォルダ>       出力先（既定：output/compare-renderers）。両方の PDF と結果の JSON（result.json）、
//                         動かした環境と時間・メモリの記録（measurement.json）を出す
// フォルダの相対パス（--fonts・--out）は、コマンドを打った場所から読む（npm run が作業フォルダを変えても同じ）。
// 環境変数 PAPERLOOM_FONTS の相対パスは、ほかのコマンド（npm run font-coverage）と同じく作業フォルダから読む。
// 前もって必要なもの：Java 21 と Maven（ライブラリを作る）、Chrome、poppler の pdftoppm と pdfinfo
// 対象：帳票の一覧（samples/catalog.json）の、試し刷りのデータがある帳票の、すべての版と
//       データの組（業務で使う版だけでなく、SKILL の手順で作った新しい版も比べるため）
// 終了コード：ページ数の違い・見た目の違いが上限を超えた・描けなかったもの・比べる組がないときは 1。
//             引数の誤り（知らないオプションなど）は 2
import { spawnSync } from 'node:child_process';
import { access, mkdir, readFile, writeFile } from 'node:fs/promises';
import { delimiter, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  numberOption,
  parseCommandArguments,
  resolveArgumentPath,
  runCommand,
} from '../lib/arguments.mjs';
import { withAppInChrome } from '../lib/chrome.mjs';
import { commandFailureOf } from '../lib/command-failure.mjs';
import { isMatched, listCompareCases, REPRESENTATIVE_FORM_IDS } from '../lib/compare-cases.mjs';
import { peakMemoryMiB, readEnvironment } from '../lib/measurement.mjs';
import { comparePdfPages, hasPdftoppm, pdfPageCount } from '../lib/page-diff.mjs';
import {
  APP_DIRECTORY,
  APP_NOT_BUILT_MESSAGE,
  FORMS_DIRECTORY,
  FORMS_MOUNTS,
  isAppBuilt,
  renderAppPage,
} from '../lib/sample-app.mjs';

const ROOT = fileURLToPath(new URL('../../', import.meta.url));
const LIBRARY_DIRECTORY = join(ROOT, 'packages/pdfbox/');
/** 引数の誤りのときに出す使い方。 */
const USAGE =
  '使い方：npm run compare-renderers -- [--fonts <フォルダ>] [--only <帳票の id>]... [--representative] [--threshold <%>] [--out <フォルダ>]';
/**
 * ライブラリを作り、クラスパスを書き出す Maven のコマンド。パスは引数に入れず、作業フォルダを packages/pdfbox にして
 * 出力先も相対パスにする（Maven はプロジェクトのフォルダから解決する）。Windows の mvn は mvn.cmd なのでシェル経由でしか
 * 起動できず、引数の配列をシェルに渡すと空白を含むパス（C:\Users\John Smith\...）が分かれ、Node.js 24 では DEP0190 の
 * 警告も出る。空白も記号もない1つの文字列にすれば、Windows と Mac・Linux のどちらのシェルでも同じに読まれる。
 */
const MAVEN_COMMAND =
  'mvn -q -B -DskipTests compile dependency:build-classpath -Dmdep.outputFile=target/classpath.txt';

/** @typedef {import('../lib/compare-cases.mjs').CompareCase} CompareCase */

/**
 * @typedef {object} Options 読んだ引数。パスはすべて絶対パス
 * @property {string} fonts Java が使う書体（TTF）のフォルダ
 * @property {string[]} only 比べる帳票の id（空ならすべて）
 * @property {number} threshold ページごとの違う画素の割合の上限（%）
 * @property {string} out 出力先
 */

/**
 * @typedef {object} CaseResult 1つの組の結果（result.json にこのまま書く）
 * @property {string} name 組の名前（<帳票の id>-v<版>-<データの id>）
 * @property {number[]} differences ページごとの違う画素の割合（%）
 * @property {number} [chromePages] ブラウザの PDF のページ数
 * @property {number} [javaPages] Java の PDF のページ数
 * @property {boolean} [ok] 一致したか
 * @property {string} [error] 描けなかったときの説明
 */

/**
 * @typedef {object} Checked すべての組を比べた結果と、その記録
 * @property {CaseResult[]} results 組ごとの結果
 * @property {Record<string, number>} durationsMs 組の名前ごとの、描いて比べるのにかかった時間（ミリ秒）
 * @property {string} chrome Chrome の版
 */

/**
 * @param {readonly string[]} argv process.argv.slice(2)
 * @returns {Options} 読んだ引数
 * @throws {import('../lib/arguments.mjs').UsageError} 知らないオプション・値のないオプション・余分な引数・数でない上限のとき
 */
function parseArguments(argv) {
  const { values } = parseCommandArguments(
    argv,
    {
      fonts: { type: 'string' },
      only: { type: 'string', multiple: true },
      representative: { type: 'boolean' },
      threshold: { type: 'string' },
      out: { type: 'string' },
    },
    0,
  );
  return {
    fonts:
      values.fonts === undefined
        ? resolve(process.env.PAPERLOOM_FONTS ?? join(ROOT, 'fonts'))
        : resolveArgumentPath(values.fonts),
    only: [...(values.only ?? []), ...(values.representative ? REPRESENTATIVE_FORM_IDS : [])],
    threshold: numberOption(values.threshold, '--threshold', { min: 0, max: 100 }) ?? 1,
    out:
      values.out === undefined
        ? join(ROOT, 'output/compare-renderers')
        : resolveArgumentPath(values.out),
  };
}

/**
 * ライブラリを作り、java コマンドのクラスパスを返す。
 *
 * @returns {Promise<string>} クラスパス
 */
async function buildLibrary() {
  const classpathFile = join(LIBRARY_DIRECTORY, 'target/classpath.txt');
  const result = spawnSync(MAVEN_COMMAND, {
    cwd: LIBRARY_DIRECTORY,
    stdio: 'inherit',
    shell: true,
  });
  if (result.status !== 0) throw new Error('Java のライブラリを作れませんでした（mvn）');
  const dependencies = (await readFile(classpathFile, 'utf8')).trim();
  return [join(LIBRARY_DIRECTORY, 'target/classes'), dependencies].join(delimiter);
}

/**
 * 帳票の一覧の、試し刷りのデータがある帳票の、すべての版とデータの組（--only の帳票だけ）。
 *
 * @param {readonly string[]} only 比べる帳票の id（空ならすべて）
 * @returns {Promise<CompareCase[]>} 比べる組
 */
async function listCases(only) {
  const catalog = JSON.parse(await readFile(join(FORMS_DIRECTORY, 'catalog.json'), 'utf8'));
  return listCompareCases(catalog, FORMS_DIRECTORY, only);
}

/**
 * @param {import('playwright-core').Page} page Chrome のページ
 * @param {string} baseUrl サンプルアプリの URL
 * @param {CompareCase} testCase 比べる組
 * @param {string} file PDF を書き出すファイル
 * @returns {Promise<number>} ページ数
 */
async function renderInChrome(page, baseUrl, testCase, file) {
  const { loadError, pdf } = await renderAppPage(page, `${baseUrl}?${testCase.query}`);
  if (pdf === undefined) {
    throw new Error(
      `ブラウザで描けません：${loadError || '帳票定義か印字データの検証でエラーになりました'}`,
    );
  }
  await writeFile(file, pdf);
  return pdfPageCount(file);
}

/**
 * @param {string} classpath java コマンドのクラスパス
 * @param {string} fonts 書体のフォルダ
 * @param {CompareCase} testCase 比べる組
 * @param {string} file PDF を書き出すファイル
 * @returns {number} ページ数
 */
function renderInJava(classpath, fonts, testCase, file) {
  const result = spawnSync(
    'java',
    [
      '-Dfile.encoding=UTF-8',
      '-cp',
      classpath,
      'dev.paperloom.pdf.RenderCommand',
      testCase.definition,
      testCase.data,
      file,
      '--fonts',
      fonts,
      '--assets',
      FORMS_DIRECTORY,
    ],
    { encoding: 'utf8' },
  );
  const failure = commandFailureOf(result);
  if (failure?.isMissing) {
    throw new Error('java を起動できません。Java をインストールし、PATH を確かめてください');
  }
  if (failure !== undefined) throw new Error(`Java で描けません：${failure.reason}`);
  return pdfPageCount(file);
}

/**
 * @param {CaseResult} result 1つの組の結果
 * @param {number} threshold 違う画素の割合の上限（%）
 */
function report(result, threshold) {
  const worst = Math.max(0, ...result.differences);
  const label = result.error ? 'NG  ' : result.ok ? 'OK  ' : 'NG  ';
  const detail = result.error
    ? result.error
    : `ページ ブラウザ ${result.chromePages}・Java ${result.javaPages}、違う画素 最大 ${worst.toFixed(2)}%（上限 ${threshold}%）`;
  console.log(`${label} ${result.name}：${detail}`);
}

/**
 * 1つの組を両方で描いて比べる。
 *
 * @param {import('playwright-core').Page} page Chrome のページ
 * @param {string} url サンプルアプリの URL
 * @param {string} classpath java コマンドのクラスパス
 * @param {Options} options 読んだ引数
 * @param {CompareCase} testCase 比べる組
 * @returns {Promise<CaseResult>} 結果
 */
async function checkCase(page, url, classpath, options, testCase) {
  const chromeFile = join(options.out, `${testCase.name}-browser.pdf`);
  const javaFile = join(options.out, `${testCase.name}-java.pdf`);
  /** @type {CaseResult} */
  const result = { name: testCase.name, differences: [] };
  try {
    result.chromePages = await renderInChrome(page, url, testCase, chromeFile);
    result.javaPages = renderInJava(classpath, options.fonts, testCase, javaFile);
    result.differences = await comparePdfPages(chromeFile, javaFile);
    const { chromePages, javaPages, differences } = result;
    result.ok = isMatched({ chromePages, javaPages, differences }, options.threshold);
  } catch (error) {
    result.ok = false;
    result.error = error instanceof Error ? error.message : String(error);
  }
  report(result, options.threshold);
  return result;
}

/**
 * @param {Options} options 読んだ引数
 * @throws {Error} サンプルアプリがビルドされていない・書体のフォルダがない・pdftoppm がないとき
 */
async function checkPrerequisites(options) {
  if (!(await isAppBuilt())) throw new Error(APP_NOT_BUILT_MESSAGE);
  await access(options.fonts).catch(() => {
    throw new Error(
      `書体のフォルダがありません：${options.fonts}（packages/pdfbox/scripts/download-fonts.sh で取得）`,
    );
  });
  if (!hasPdftoppm()) throw new Error('pdftoppm（poppler）が見つかりません');
}

/**
 * @param {Options} options 読んだ引数
 * @param {readonly CompareCase[]} cases 比べる組
 * @param {string} classpath java コマンドのクラスパス
 * @returns {Promise<Checked>} 結果と記録
 */
function checkCases(options, cases, classpath) {
  // Chrome を起動できなかったときも、サーバーを閉じてプロセスを終わらせる（withAppInChrome）。
  return withAppInChrome(APP_DIRECTORY, FORMS_MOUNTS, async (page, url) => {
    /** @type {Checked} */
    const checked = {
      results: [],
      durationsMs: {},
      chrome: page.context().browser()?.version() ?? '不明',
    };
    for (const testCase of cases) {
      const startedAt = performance.now();
      checked.results.push(await checkCase(page, url, classpath, options, testCase));
      checked.durationsMs[testCase.name] = Math.round(performance.now() - startedAt);
    }
    return checked;
  });
}

/**
 * 動かした環境と、かかった時間・メモリを書き出す。結果は承認していない候補なので、approved は常に false にする
 * （人が確かめるまで、正しい結果として扱わないため）。
 *
 * @param {Options} options 読んだ引数
 * @param {Checked} checked 結果と記録
 */
async function writeMeasurement(options, { results, durationsMs, chrome }) {
  const measurement = {
    approved: false,
    threshold: options.threshold,
    environment: await readEnvironment(chrome, options.fonts),
    totalMs: Object.values(durationsMs).reduce((sum, duration) => sum + duration, 0),
    peakMemoryMiB: peakMemoryMiB(),
    cases: results.map((result) => ({ ...result, durationMs: durationsMs[result.name] })),
  };
  const file = join(options.out, 'measurement.json');
  await writeFile(file, `${JSON.stringify(measurement, null, 2)}\n`);
}

/**
 * すべての組を比べる。
 *
 * @param {Options} options 読んだ引数
 * @returns {Promise<number>} 終了コード。すべて一致なら 0、そうでなければ 1
 */
async function compareAll(options) {
  // --only の誤りは、時間のかかるライブラリの作成より前に知らせる。
  const cases = await listCases(options.only);
  await checkPrerequisites(options);
  const classpath = await buildLibrary();
  await mkdir(options.out, { recursive: true });
  const checked = await checkCases(options, cases, classpath);
  const { results } = checked;
  await writeFile(join(options.out, 'result.json'), `${JSON.stringify(results, null, 2)}\n`);
  await writeMeasurement(options, checked);
  const failures = results.filter((result) => !result.ok).length;
  console.log(
    `\n${results.length} 件中 ${results.length - failures} 件が一致、${failures} 件が不一致`,
  );
  return failures === 0 ? 0 : 1;
}

await runCommand(USAGE, async () => {
  const options = parseArguments(process.argv.slice(2));
  // 比べられないとき（--only の誤り・前もって必要なものがない・ライブラリを作れない・描けない）は、
  // 場所ではなく説明だけを出して 1 にする。どれも直し方を説明に書いた、想定した失敗のため。
  return compareAll(options).catch((/** @type {unknown} */ error) => {
    console.error(error instanceof Error ? error.message : error);
    return 1;
  });
});
