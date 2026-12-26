// 任意の帳票定義と印字データを、ヘッドレスの Chrome で描画して確かめる（開発標準 13章）。
// 検証結果・描画の診断・PDF・ページの画像を出す。AIが帳票定義を書いた後の確認に使う。
//
// 使い方：npm run build && npm run render-check -- <帳票定義.json> [印字データ.json] [オプション]
//   --out <フォルダ>       出力先（既定：output/render-check）。帳票と版ごとのフォルダに PDF と画像を出す
//   --assets <フォルダ>    画像の相対パスの起点。既定は、帳票定義から上にたどって最初に catalog.json がある
//                         フォルダ（なければ帳票定義のフォルダ）。サンプルアプリと同じ解決のしかたにする
//   --expect-pages <数>   期待するページ数。違えば失敗にする
//   --json                結果をJSONで出力する
// ファイルとフォルダの相対パスは、コマンドを打った場所から読む（npm run が作業フォルダを変えても同じ）。
// 終了コード：エラー・読み込みの失敗・ページ数の違いがあれば 1。引数の誤り（知らないオプションなど）は 2
import { spawnSync } from 'node:child_process';
import { mkdir, readdir, readFile, rm, writeFile } from 'node:fs/promises';
import { basename, dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  numberOption,
  parseCommandArguments,
  resolveArgumentPath,
  runCommand,
  UsageError,
} from '../../packages/cli/src/lib/arguments.mjs';
import { findCatalogDirectory } from '../../packages/cli/src/lib/catalog-directory.mjs';
import { countPdfPages, withAppInChrome } from '../../packages/cli/src/lib/chrome.mjs';
import { commandFailureOf } from '../../packages/cli/src/lib/command-failure.mjs';
import { outputDirectoryOf } from '../../packages/cli/src/lib/output-directory.mjs';
import { APP_DIRECTORY, APP_NOT_BUILT_MESSAGE, isAppBuilt } from '../lib/sample-app.mjs';
import { renderFormPage } from '../../packages/cli/src/lib/form-page.mjs';
import { mountedFileUrl } from '../../packages/cli/src/lib/static-server.mjs';

const DEFAULT_OUTPUT = fileURLToPath(new URL('../../output/render-check/', import.meta.url));
/** 画像にするページの上限。長い一覧で画像が増えすぎないようにする。 */
const MAX_IMAGES = 6;
/** 画像の解像度（dpi）。ラベルの細かい文字も読める値。 */
const IMAGE_DPI = 200;
const USAGE =
  '使い方：npm run render-check -- <帳票定義.json> [印字データ.json] [--out <フォルダ>] [--assets <フォルダ>] [--expect-pages <数>] [--json]';

/**
 * @typedef {object} Options 読んだ引数。パスはすべて絶対パス
 * @property {string} definitionFile 帳票定義のファイル
 * @property {string | undefined} dataFile 印字データのファイル
 * @property {string} out 出力先
 * @property {string | undefined} assets 画像の相対パスの起点（指定がなければ undefined）
 * @property {number | undefined} expectPages 期待するページ数
 * @property {boolean} asJson 結果を JSON で出すか
 */

/**
 * @typedef {object} Report 結果（--json ではこのまま出す）
 * @property {string} definition 帳票定義のファイル
 * @property {string | undefined} data 印字データのファイル
 * @property {import('../../packages/cli/src/lib/chrome.mjs').ScreenIssue[]} issues 検証結果と描画の診断
 * @property {string} loadError 読み込みの失敗の説明（なければ空）
 * @property {string[]} images ページの画像
 * @property {string} [pdf] PDF（描けたときだけ）
 * @property {number} [pages] PDF のページ数
 * @property {number} [expectedPages] 期待するページ数
 * @property {string} [note] 画像を作れなかったときの説明
 */

/**
 * @param {readonly string[]} argv process.argv.slice(2)
 * @returns {Options} 読んだ引数
 * @throws {UsageError} 知らないオプション・値のないオプション・多すぎる引数・帳票定義の指定がないとき
 */
function parseArguments(argv) {
  const { values, positionals } = parseCommandArguments(
    argv,
    {
      out: { type: 'string' },
      assets: { type: 'string' },
      'expect-pages': { type: 'string' },
      json: { type: 'boolean' },
    },
    2,
  );
  const [definitionFile, dataFile] = positionals;
  if (definitionFile === undefined) throw new UsageError('帳票定義のファイルを指定してください');
  return {
    definitionFile: resolveArgumentPath(definitionFile),
    dataFile: dataFile === undefined ? undefined : resolveArgumentPath(dataFile),
    out: values.out === undefined ? DEFAULT_OUTPUT : resolveArgumentPath(values.out),
    assets: values.assets === undefined ? undefined : resolveArgumentPath(values.assets),
    expectPages: numberOption(values['expect-pages'], '--expect-pages', { integer: true, min: 1 }),
    asJson: values.json === true,
  };
}

/**
 * @param {string} definitionFile 帳票定義のファイル
 * @param {string | undefined} dataFile 印字データのファイル
 * @param {string} assetDirectory 画像の相対パスの起点
 */
async function renderInChrome(definitionFile, dataFile, assetDirectory) {
  /** @type {Record<string, string>} */
  const mounts = {
    '/__check/definition/': dirname(definitionFile),
    '/__check/assets/': assetDirectory,
  };
  // ファイル名は URL のパスとしてエスケープする（100%-label.json や a#b.json も読めるように）。
  const params = new URLSearchParams({
    definition: mountedFileUrl('/__check/definition/', basename(definitionFile)),
    assets: '/__check/assets/',
  });
  if (dataFile !== undefined) {
    mounts['/__check/data/'] = dirname(dataFile);
    params.set('data', mountedFileUrl('/__check/data/', basename(dataFile)));
  }
  return withAppInChrome(APP_DIRECTORY, mounts, (page, url) =>
    renderFormPage(page, `${url}?${params}`),
  );
}

/**
 * PDF のページを画像（page-1.png など）にする。pdftoppm（poppler）がないか、失敗したら作らない。
 *
 * @param {string} pdfFile PDF のファイル
 * @param {string} directory 画像を書き出すフォルダ
 * @returns {Promise<{ images: string[], note: string | undefined }>} 作った画像の場所と、作れなかったときの説明
 */
async function writePageImages(pdfFile, directory) {
  const result = spawnSync('pdftoppm', [
    '-r',
    String(IMAGE_DPI),
    '-l',
    String(MAX_IMAGES),
    '-png',
    pdfFile,
    join(directory, 'page'),
  ]);
  const failure = commandFailureOf(result);
  if (failure !== undefined) {
    const cause = failure.isMissing ? 'がないため' : `が失敗したため（${failure.reason}）`;
    return {
      images: [],
      note: `pdftoppm ${cause}、ページの画像は作っていません（PDF を開いて確認してください）`,
    };
  }
  const files = (await readdir(directory)).filter((file) => file.endsWith('.png')).sort();
  return { images: files.map((file) => join(directory, file)), note: undefined };
}

/**
 * @param {Report} report 結果
 * @returns {string} 人が読む形の結果
 */
function formatReport(report) {
  const lines = [`帳票定義：${report.definition}`, `印字データ：${report.data ?? '（なし）'}`];
  if (report.loadError) lines.push(`読み込みの失敗：${report.loadError}`);
  if (report.pdf) lines.push(`PDF：${report.pdf}（${report.pages} ページ）`);
  if (report.expectedPages !== undefined) lines.push(`期待するページ数：${report.expectedPages}`);
  for (const image of report.images) lines.push(`画像：${image}`);
  if (report.note) lines.push(report.note);
  lines.push(
    report.issues.length === 0
      ? '検証結果・診断：問題はありません'
      : `検証結果・診断：${report.issues.length} 件`,
  );
  for (const { severity, code, path, message, componentId, source } of report.issues) {
    const id = componentId ? `（${componentId}）` : '';
    const from = source ? `［共通部品 ${source.file} の ${source.path}］` : '';
    lines.push(
      `  ${severity === 'error' ? 'エラー' : '警告  '} ${code}  ${path || '/'}${id}${from}  ${message}`,
    );
  }
  return lines.join('\n');
}

/**
 * 描画して PDF と画像を書き出し、結果をまとめる。
 *
 * @param {Options} options 読んだ引数
 * @returns {Promise<Report>} 結果
 */
async function createReport(options) {
  const { definitionFile, dataFile } = options;
  const definition = JSON.parse((await readFile(definitionFile, 'utf8')).replace(/^﻿/, ''));
  // 帳票と版ごとのフォルダに出す。前回の結果が混ざらないよう、先に空にする。描けなかったときも空のままにし、
  // 前回の画像を今回の結果と見誤らないようにする。フォルダの名前は、形を確かめた id と version だけで作る。
  const directory = outputDirectoryOf(options.out, definition);
  await rm(directory, { recursive: true, force: true });
  await mkdir(directory, { recursive: true });
  const assetDirectory =
    options.assets ?? findCatalogDirectory(dirname(definitionFile)) ?? dirname(definitionFile);
  const rendered = await renderInChrome(definitionFile, dataFile, assetDirectory);
  /** @type {Report} */
  const report = {
    definition: definitionFile,
    data: dataFile,
    issues: rendered.issues,
    loadError: rendered.loadError,
    images: [],
  };
  if (rendered.pdf !== undefined) {
    const pdf = join(directory, 'form.pdf');
    report.pdf = pdf;
    report.pages = countPdfPages(rendered.pdf);
    report.expectedPages = options.expectPages;
    await writeFile(pdf, rendered.pdf);
    Object.assign(report, await writePageImages(pdf, directory));
  }
  return report;
}

/**
 * @param {Report} report 結果
 * @param {Options} options 読んだ引数
 * @returns {number} エラー・読み込みの失敗・描画できなかった・ページ数の違いのどれかがあれば 1
 */
function exitCodeOf(report, options) {
  const hasError =
    report.issues.some((issue) => issue.severity === 'error') || Boolean(report.loadError);
  const pageMismatch = options.expectPages !== undefined && report.pages !== options.expectPages;
  return hasError || pageMismatch || report.pdf === undefined ? 1 : 0;
}

await runCommand(USAGE, async () => {
  const options = parseArguments(process.argv.slice(2));
  if (!(await isAppBuilt())) {
    console.error(APP_NOT_BUILT_MESSAGE);
    return 2;
  }
  const report = await createReport(options);
  console.log(options.asJson ? JSON.stringify(report, null, 2) : formatReport(report));
  return exitCodeOf(report, options);
});
