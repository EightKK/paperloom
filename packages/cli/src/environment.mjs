// 描画に必要なもの（Chrome・Java・書体・poppler）がそろっているかを調べる。doctor が一覧で知らせ、描画するコマンドは、
// 足りなければ何も省かずに終了コード 3 で止まる。
import { spawnSync } from 'node:child_process';
import { access, readFile } from 'node:fs/promises';
import { delimiter, join } from 'node:path';
import { DependencyError } from './errors.mjs';
import { sha256Of } from './lib/baselines.mjs';
import { launchChrome } from './lib/chrome.mjs';
import { versionLineOf } from './lib/measurement.mjs';
import { FONT_TOOLS_DIRECTORY, JAVA_DIRECTORY, TOOL, WEB_DIRECTORY } from './tool.mjs';

const MIN_NODE = 22;
const MIN_JAVA = 21;

/**
 * @typedef {object} EnvironmentCheck 1つの検査の結果
 * @property {string} name 調べたもの
 * @property {boolean} ok そろっているか
 * @property {string} detail 版や場所。足りないときは、その内容
 * @property {string} [remedy] 足りないときの対処
 */

/** @typedef {{ renderers: readonly import('./config.mjs').Renderer[], fonts: string }} Requirements */

/**
 * @param {Requirements} requirements 使う描画と、書体のフォルダ
 * @returns {Promise<EnvironmentCheck[]>}
 * @example await checkEnvironment({ renderers: ['browser'], fonts: 'fonts' })
 */
export async function checkEnvironment({ renderers, fonts }) {
  return [
    checkNode(),
    ...checkPoppler(),
    ...(renderers.includes('browser') ? [await checkPages(), await checkChrome()] : []),
    ...(renderers.includes('java')
      ? [checkJava(), await checkJavaLibrary(JAVA_DIRECTORY, TOOL.version), await checkFonts(fonts)]
      : []),
  ];
}

/**
 * @param {Requirements} requirements 使う描画と、書体のフォルダ
 * @throws {DependencyError} 足りないものがあるとき
 * @example await requireEnvironment(settings)
 */
export async function requireEnvironment(requirements) {
  const missing = (await checkEnvironment(requirements)).filter(({ ok }) => !ok);
  if (missing.length === 0) return;
  const lines = missing.map(describeCheck);
  throw new DependencyError(
    `描画に必要なものが足りないため、検査を実行していません\n${lines.join('\n')}`,
    missing,
  );
}

/**
 * @param {EnvironmentCheck} check 検査の結果
 * @returns {string} 画面に出す文
 * @example describeCheck({ name: 'Java', ok: true, detail: '21' }) // 'OK   Java：21'
 */
export function describeCheck({ name, ok, detail, remedy }) {
  return `${ok ? 'OK' : 'NG'}   ${name}：${detail}${remedy === undefined ? '' : `\n       対処：${remedy}`}`;
}

/** @returns {EnvironmentCheck} */
function checkNode() {
  const ok = Number(process.versions.node.split('.')[0]) >= MIN_NODE;
  const remedy = `Node.js ${MIN_NODE} 以上をインストールしてください`;
  return { name: 'Node.js', ok, detail: process.version, ...(ok ? {} : { remedy }) };
}

/** @returns {EnvironmentCheck[]} */
function checkPoppler() {
  return ['pdftoppm', 'pdfinfo'].map((command) => {
    const result = spawnSync(command, ['-v'], { encoding: 'utf8' });
    return result.error === undefined
      ? { name: command, ok: true, detail: versionLineOf(`${result.stdout}\n${result.stderr}`) }
      : {
          name: command,
          ok: false,
          detail: '起動できません',
          remedy: 'poppler（Linux では poppler-utils）をインストールし、PATH を設定してください',
        };
  });
}

/** @returns {Promise<EnvironmentCheck>} */
async function checkPages() {
  const name = '帳票を描く画面';
  const file = join(WEB_DIRECTORY, 'render.html');
  return (await exists(file))
    ? { name, ok: true, detail: file }
    : { name, ok: false, detail: `${file} がありません`, remedy: REINSTALL };
}

const REINSTALL = `${TOOL.name} をインストールし直してください`;

/** @returns {Promise<EnvironmentCheck>} */
async function checkChrome() {
  const name = 'Chrome・Edge';
  try {
    const browser = await launchChrome();
    const detail = browser.version();
    await browser.close();
    return { name, ok: true, detail };
  } catch (error) {
    // playwright は、説明の後ろに起動の記録を長く付ける。
    const detail = (error instanceof Error ? error.message : String(error)).split('\n')[0] ?? '';
    const remedy =
      'Google Chrome か Microsoft Edge をインストールするか、環境変数 CHROME_PATH に実行ファイルの場所を指定してください';
    return { name, ok: false, detail, remedy };
  }
}

/** @returns {EnvironmentCheck} */
function checkJava() {
  const result = spawnSync('java', ['-version'], { encoding: 'utf8' });
  const line = versionLineOf(`${result.stdout ?? ''}\n${result.stderr ?? ''}`);
  const major = Number(/version "(\d+)/.exec(line)?.[1]);
  const ok = major >= MIN_JAVA;
  const detail = result.error === undefined ? line : '起動できません';
  const remedy = `Java ${MIN_JAVA} 以上をインストールし、PATH を設定してください`;
  return { name: 'Java', ok, detail, ...(ok ? {} : { remedy }) };
}

/**
 * 同梱した JAR が、CLI と同じ版で、壊れていないかを調べる。版の違う JAR で描くと、ブラウザとの違いや検証の誤りが、
 * 帳票の問題に見えるため。
 *
 * @param {string} directory JAR のフォルダ
 * @param {string} version CLI の版
 * @returns {Promise<EnvironmentCheck>}
 * @example await checkJavaLibrary('dist/java', '0.1.0')
 */
export async function checkJavaLibrary(directory, version) {
  const name = 'Java のライブラリ（JAR）';
  const failed = (/** @type {string} */ detail) => ({ name, ok: false, detail, remedy: REINSTALL });
  const manifest = await readJavaManifest(directory);
  if (manifest === undefined) return failed(`${directory} に JAR がありません`);
  if (manifest.version !== version) {
    return failed(`版が違います（CLI は ${version}、JAR は ${manifest.version}）`);
  }
  for (const [file, hash] of Object.entries(manifest.files)) {
    const bytes = await readFile(join(directory, file)).catch(() => undefined);
    if (bytes === undefined) return failed(`${file} がありません`);
    if (sha256Of(bytes) !== hash) return failed(`${file} が壊れています`);
  }
  return { name, ok: true, detail: manifest.version };
}

/**
 * @param {string} directory JAR のフォルダ
 * @returns {Promise<{ version: string, files: Record<string, string> } | undefined>} 版と、ファイルごとの SHA-256
 */
async function readJavaManifest(directory) {
  const text = await readFile(join(directory, 'manifest.json'), 'utf8').catch(() => undefined);
  return text === undefined ? undefined : JSON.parse(text);
}

/**
 * java コマンドのクラスパス。
 *
 * @returns {Promise<string>}
 * @throws {Error} JAR がないとき（先に requireEnvironment で確かめる）
 */
export async function bundledClasspath() {
  const manifest = await readJavaManifest(JAVA_DIRECTORY);
  if (manifest === undefined) throw new Error(`${JAVA_DIRECTORY} に JAR がありません`);
  return Object.keys(manifest.files)
    .map((file) => join(JAVA_DIRECTORY, file))
    .join(delimiter);
}

/**
 * 帳票が使う書体だけでなく、すべての書体を求める。書体にない文字はほかの書体で描くので、一部しかないと、
 * 書体のそろった環境と違う結果になるため。
 *
 * @param {string} directory 書体のフォルダ
 * @returns {Promise<EnvironmentCheck>}
 */
async function checkFonts(directory) {
  const name = '書体（TTF）';
  const list = await readFile(join(FONT_TOOLS_DIRECTORY, 'fonts.sha256'), 'utf8').catch(() => '');
  const files = list.split(/\r?\n/).flatMap((line) => line.split(/\s+/)[1] ?? []);
  if (files.length === 0) {
    return { name, ok: false, detail: '書体の一覧がありません', remedy: REINSTALL };
  }
  const found = await Promise.all(files.map((file) => exists(join(directory, file))));
  const missing = files.filter((_, index) => !found[index]);
  if (missing.length === 0) return { name, ok: true, detail: `${directory}（${files.length} 個）` };
  const script = join(FONT_TOOLS_DIRECTORY, 'download-fonts.sh');
  return {
    name,
    ok: false,
    detail: `${directory} に ${missing.join('・')} がありません`,
    remedy: `sh "${script}" "${directory}" で取得するか、--fonts か設定の fonts で、書体のあるフォルダを指定してください`,
  };
}

/**
 * @param {string} file ファイル
 * @returns {Promise<boolean>} あるか
 */
function exists(file) {
  return access(file).then(
    () => true,
    () => false,
  );
}
