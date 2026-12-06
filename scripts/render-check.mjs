// 任意の帳票定義と印字データを、ヘッドレスの Chrome で描画して確かめる（開発標準 13章）。
// 検証結果・描画の診断・PDF・ページの画像を出す。AIが帳票定義を書いた後の確認に使う。
//
// 使い方：npm run build && npm run render-check -- <帳票定義.json> [印字データ.json] [オプション]
//   --out <フォルダ>       出力先（既定：output/render-check）。帳票と版ごとのフォルダに PDF と画像を出す
//   --assets <フォルダ>    画像の相対パスの起点。既定は、帳票定義から上にたどって最初に catalog.json がある
//                         フォルダ（なければ帳票定義のフォルダ）。サンプルアプリと同じ解決のしかたにする
//   --expect-pages <数>   期待するページ数。違えば失敗にする
//   --json                結果をJSONで出力する
// 終了コード：エラー・読み込みの失敗・ページ数の違いがあれば 1。引数の誤り（知らないオプションなど）は 2
import { spawnSync } from 'node:child_process';
import { mkdir, readdir, readFile, rm, writeFile } from 'node:fs/promises';
import { basename, dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { numberOption, parseCommandArguments, UsageError } from './lib/arguments.mjs';
import { findCatalogDirectory } from './lib/catalog-directory.mjs';
import { countPdfPages, withAppInChrome } from './lib/chrome.mjs';
import { outputDirectoryOf } from './lib/output-directory.mjs';
import {
  APP_DIRECTORY,
  APP_NOT_BUILT_MESSAGE,
  isAppBuilt,
  renderAppPage,
} from './lib/sample-app.mjs';
import { mountedFileUrl } from './lib/static-server.mjs';

const DEFAULT_OUTPUT = fileURLToPath(new URL('../output/render-check/', import.meta.url));
/** 画像にするページの上限。長い一覧で画像が増えすぎないようにする。 */
const MAX_IMAGES = 6;
/** 画像の解像度（dpi）。ラベルの細かい文字も読める値。 */
const IMAGE_DPI = 200;
const USAGE =
  '使い方：npm run render-check -- <帳票定義.json> [印字データ.json] [--out <フォルダ>] [--assets <フォルダ>] [--expect-pages <数>] [--json]';

/** @throws {UsageError} 知らないオプション・値のないオプション・多すぎる引数・帳票定義の指定がないとき */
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
  if (positionals.length === 0) throw new UsageError('帳票定義のファイルを指定してください');
  return {
    files: positionals.map((file) => resolve(file)),
    out: values.out === undefined ? DEFAULT_OUTPUT : resolve(values.out),
    assets: values.assets === undefined ? undefined : resolve(values.assets),
    expectPages: numberOption(values['expect-pages'], '--expect-pages', { integer: true, min: 1 }),
    asJson: values.json === true,
  };
}

async function renderInChrome(definitionFile, dataFile, assetDirectory) {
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
    renderAppPage(page, `${url}?${params}`),
  );
}

/**
 * PDF のページを画像（page-1.png など）にする。pdftoppm（poppler）がなければ作らない。
 * @returns 作った画像の場所と、作れなかったときの説明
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
  if (result.error !== undefined || result.status !== 0) {
    return {
      images: [],
      note: 'pdftoppm がないため、ページの画像は作っていません（PDF を開いて確認してください）',
    };
  }
  const files = (await readdir(directory)).filter((file) => file.endsWith('.png')).sort();
  return { images: files.map((file) => join(directory, file)), note: undefined };
}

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
  for (const issue of report.issues) {
    lines.push(
      `  ${issue.severity === 'error' ? 'エラー' : '警告  '} ${issue.code}  ${issue.path || '/'}  ${issue.message}`,
    );
  }
  return lines.join('\n');
}

/** 描画して PDF と画像を書き出し、結果をまとめる。 */
async function createReport(definitionFile, dataFile, options) {
  const definition = JSON.parse((await readFile(definitionFile, 'utf8')).replace(/^\uFEFF/, ''));
  // 帳票と版ごとのフォルダに出す。前回の結果が混ざらないよう、先に空にする。描けなかったときも空のままにし、
  // 前回の画像を今回の結果と見誤らないようにする。フォルダの名前は、形を確かめた id と version だけで作る。
  const directory = outputDirectoryOf(options.out, definition);
  await rm(directory, { recursive: true, force: true });
  await mkdir(directory, { recursive: true });
  const assetDirectory =
    options.assets ?? findCatalogDirectory(dirname(definitionFile)) ?? dirname(definitionFile);
  const rendered = await renderInChrome(definitionFile, dataFile, assetDirectory);
  const report = {
    definition: definitionFile,
    data: dataFile,
    issues: rendered.issues,
    loadError: rendered.loadError,
    images: [],
  };
  if (rendered.pdf !== undefined) {
    report.pdf = join(directory, 'form.pdf');
    report.pages = countPdfPages(rendered.pdf);
    report.expectedPages = options.expectPages;
    await writeFile(report.pdf, rendered.pdf);
    Object.assign(report, await writePageImages(report.pdf, directory));
  }
  return report;
}

/** エラー・読み込みの失敗・描画できなかった・ページ数の違いのどれかがあれば 1。 */
function exitCodeOf(report, options) {
  const hasError =
    report.issues.some((issue) => issue.severity === 'error') || Boolean(report.loadError);
  const pageMismatch = options.expectPages !== undefined && report.pages !== options.expectPages;
  return hasError || pageMismatch || report.pdf === undefined ? 1 : 0;
}

async function main() {
  let options;
  try {
    options = parseArguments(process.argv.slice(2));
  } catch (error) {
    if (!(error instanceof UsageError)) throw error;
    console.error(`${error.message}
${USAGE}`);
    return 2;
  }
  const [definitionFile, dataFile] = options.files;
  if (!(await isAppBuilt())) {
    console.error(APP_NOT_BUILT_MESSAGE);
    return 2;
  }
  const report = await createReport(definitionFile, dataFile, options);
  console.log(options.asJson ? JSON.stringify(report, null, 2) : formatReport(report));
  return exitCodeOf(report, options);
}

process.exitCode = await main();
