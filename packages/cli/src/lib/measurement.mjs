// 確認のコマンドを動かした環境（OS・Chrome・JDK・poppler・書体の版）を調べる。
// 描いた結果は環境で変わるので、あとの計測と比べるときに、同じ条件かどうかを見分けられるようにする。
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { readdir, readFile } from 'node:fs/promises';
import { availableParallelism, release, totalmem, type } from 'node:os';
import { join } from 'node:path';

const BYTES_PER_MIB = 1024 * 1024;
const KIB_PER_MIB = 1024;
/** 描くのに使わなかったものの版。 */
const NOT_USED = '使用しない';

/**
 * @typedef {object} Environment 確認のコマンドを動かした環境
 * @property {string} os OS の種類・版・CPU の種類
 * @property {number} cpus 使える CPU の数
 * @property {number} memoryMiB メモリの大きさ
 * @property {string} node Node.js の版
 * @property {string} chrome Chrome の版
 * @property {string} java JDK の版
 * @property {string} poppler pdftoppm の版
 * @property {Record<string, string>} fonts 書体（TTF）のファイル名ごとの SHA-256
 */

/**
 * コマンドの出力から、版の行を取り出す。java は環境変数 JAVA_TOOL_OPTIONS などの中身も一緒に出すことがあり、
 * 記録に残さないよう、版の行だけを使う。
 *
 * @param {string} output コマンドの出力
 * @returns {string} 版の行。なければ「不明」
 * @example versionLineOf('Picked up JAVA_TOOL_OPTIONS: -Dx\nopenjdk version "21.0.1"') // 'openjdk version "21.0.1"'
 */
export function versionLineOf(output) {
  const line = output.split(/\r?\n/).find((text) => /^\S+ version /.test(text));
  return line?.trim() ?? '不明';
}

/**
 * @param {string} command コマンド
 * @param {string} option 版を出すオプション
 * @returns {string} 版の行
 */
function commandVersion(command, option) {
  const result = spawnSync(command, [option], { encoding: 'utf8' });
  // java -version と pdftoppm -v は、版を標準エラーに出す。
  return versionLineOf(`${result.stdout ?? ''}\n${result.stderr ?? ''}`);
}

/**
 * 書体のファイルの SHA-256。配布元（Google Fonts の main）は版を固定していないので、中身で見分ける。
 *
 * @param {string} directory 書体（TTF）のフォルダ
 * @returns {Promise<Record<string, string>>} ファイル名ごとの SHA-256（名前の順）
 */
async function fontHashes(directory) {
  const names = (await readdir(directory)).filter((name) => name.endsWith('.ttf')).sort();
  const entries = await Promise.all(
    names.map(async (name) => {
      const bytes = await readFile(join(directory, name));
      return [name, createHash('sha256').update(bytes).digest('hex')];
    }),
  );
  return Object.fromEntries(entries);
}

/**
 * @param {string | undefined} chrome Chrome の版（起動した Browser の version()）。ブラウザで描かないなら undefined
 * @param {string | undefined} fonts Java が使う書体（TTF）のフォルダ。Java で描かないなら undefined
 * @returns {Promise<Environment>} 今の環境
 * @example await readEnvironment(browser.version(), 'fonts')
 */
export async function readEnvironment(chrome, fonts) {
  return {
    os: `${type()} ${release()} ${process.arch}`,
    cpus: availableParallelism(),
    memoryMiB: Math.round(totalmem() / BYTES_PER_MIB),
    node: process.version,
    chrome: chrome ?? NOT_USED,
    java: fonts === undefined ? NOT_USED : commandVersion('java', '-version'),
    poppler: commandVersion('pdftoppm', '-v'),
    fonts: fonts === undefined ? {} : await fontHashes(fonts),
  };
}

/**
 * このプロセスが使ったメモリの最大（MiB）。画像を読んで比べる分を含み、別のプロセスの Chrome・java・pdftoppm の分は含まない。
 *
 * @returns {number} メモリの最大（MiB）
 * @example peakMemoryMiB() // 210
 */
export function peakMemoryMiB() {
  return Math.round(process.resourceUsage().maxRSS / KIB_PER_MIB);
}
