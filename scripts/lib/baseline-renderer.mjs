// 帳票をブラウザと Java で描き、基準と同じ形（baselines.mjs）で書き出す。承認する候補を作るのと、承認済みの基準と
// 比べるのに使う。
import { spawnSync } from 'node:child_process';
import { access, mkdir, readdir, readFile, rename, rm } from 'node:fs/promises';
import { basename, dirname, join } from 'node:path';
import { isAssetPath, renderTraceSchema } from '@paperloom/core';
import { pageImageName, sha256Of, writeBaseline } from './baselines.mjs';
import { commandFailureOf } from './command-failure.mjs';
import { loadDefinition } from './form-tests.mjs';
import { renderInJava } from './java-renderer.mjs';
import { FORMS_DIRECTORY, FORMS_MOUNTS, readRenderTrace, renderAppPage } from './sample-app.mjs';
import { mountedFileUrl } from './static-server.mjs';

/** ページ画像の解像度。ラベルの細かい文字も見分けられ、全帳票で 20MB ほどに収まる値。 */
export const BASELINE_DPI = 150;

/** @typedef {import('./compare-cases.mjs').CompareCase} CompareCase */

/**
 * @typedef {object} RendererContext 描くのに要るもの。すべての組で使い回す
 * @property {import('playwright-core').Page} page Chrome のページ
 * @property {string} url サンプルアプリの URL
 * @property {string} classpath java コマンドのクラスパス
 * @property {string} fonts 書体（TTF）のフォルダ
 * @property {import('./measurement.mjs').Environment} environment 描く環境
 */

/**
 * 組を、一覧にない帳票定義か印字データで描くものに差し替える。ブラウザに渡す配信の割り当ても返す。
 *
 * @param {CompareCase} testCase 差し替える組
 * @param {{ definition?: string | undefined, data?: string | undefined }} files 代わりに使うファイル（絶対パス）
 * @returns {{ testCase: CompareCase, mounts: Record<string, string> }}
 * @example replaceFiles(testCase, { definition: '/work/item-label-v3.json' })
 */
export function replaceFiles(testCase, files) {
  const definition = files.definition ?? testCase.definition;
  const data = files.data ?? testCase.data;
  const query = new URLSearchParams({
    definition: mountedFileUrl('/__check/definition/', basename(definition)),
    data: mountedFileUrl('/__check/data/', basename(data)),
    assets: '/forms/',
  });
  return {
    testCase: { ...testCase, definition, data, query: query.toString() },
    mounts: {
      ...FORMS_MOUNTS,
      '/__check/definition/': dirname(definition),
      '/__check/data/': dirname(data),
    },
  };
}

/**
 * 帳票を両方で描き、結果をフォルダに書き出す。
 *
 * @param {RendererContext} context 描くのに要るもの
 * @param {CompareCase} testCase 描く組
 * @param {string} directory 書き出すフォルダ。先に空にする
 * @throws {Error} 描けないとき
 * @example await renderBaseline(context, testCase, 'output/baselines/itemLabel-v2-batch')
 */
export async function renderBaseline(context, testCase, directory) {
  await rm(directory, { recursive: true, force: true });
  await mkdir(directory, { recursive: true });
  const definition = await loadDefinition(testCase.definition);
  const browserTrace = await traceInBrowser(context, testCase);
  const javaFile = join(directory, 'java.pdf');
  const javaTraceFile = join(directory, 'java.trace.json');
  const pages = renderInJava(context.classpath, {
    definition: testCase.definition,
    data: testCase.data,
    file: javaFile,
    fonts: context.fonts,
    assets: FORMS_DIRECTORY,
    trace: javaTraceFile,
  });
  const javaTrace = JSON.parse(await readFile(javaTraceFile, 'utf8'));
  await writePageImages(javaFile, directory, pages);
  const { chrome, java, poppler } = context.environment;
  const { form, dataset } = testCase;
  const info = {
    ...{ form, version: definition.version, dataset, paper: definition.paper, pages },
    conditions: await conditionsOf(testCase, context.environment.fonts),
    environment: { chrome, java, poppler },
  };
  const traces = [browserTrace, javaTrace].map((trace) => renderTraceSchema.parse(trace));
  await writeBaseline(directory, info, definition, traces);
}

/**
 * @param {RendererContext} context 描くのに要るもの
 * @param {CompareCase} testCase 描く組
 * @returns {Promise<unknown>} 描画の記録
 */
async function traceInBrowser({ page, url }, testCase) {
  const { issues, loadError, pdf } = await renderAppPage(page, `${url}?${testCase.query}&trace=1`);
  if (pdf === undefined) {
    const reasons = issues.map(({ code, path, message }) => `${code} ${path} ${message}`);
    throw new Error(`ブラウザで描けません：${loadError || reasons.join('、')}`);
  }
  return readRenderTrace(page);
}

/**
 * @param {string} pdfFile PDF のファイル
 * @param {string} directory 書き出すフォルダ
 * @param {number} pages ページ数
 */
async function writePageImages(pdfFile, directory, pages) {
  const args = ['-r', String(BASELINE_DPI), '-png', pdfFile, join(directory, 'raw')];
  const failure = commandFailureOf(spawnSync('pdftoppm', args));
  if (failure !== undefined) throw new Error(`pdftoppm で画像にできません：${failure.reason}`);
  // pdftoppm はページ数に合わせて番号に 0 を足す。ページが増えたときに名前が変わらないよう、番号だけにする。
  const names = (await readdir(directory)).filter((name) => /^raw-\d+\.png$/.test(name));
  if (names.length !== pages)
    throw new Error(`ページの画像が足りません：${names.length}／${pages}`);
  for (const name of names) {
    const page = Number(/\d+/.exec(name)?.[0]);
    await rename(join(directory, name), join(directory, pageImageName(page)));
  }
}

/**
 * 描く元になったもののハッシュ。
 *
 * @param {CompareCase} testCase 描く組
 * @param {Readonly<Record<string, string>>} fonts 書体のファイルとハッシュ
 * @returns {Promise<import('./baselines.mjs').BaselineConditions>}
 * @example await conditionsOf(testCase, environment.fonts)
 */
export async function conditionsOf(testCase, fonts) {
  const data = JSON.parse(await readFile(testCase.data, 'utf8'));
  const definition = await loadDefinition(testCase.definition);
  /** @type {Record<string, string>} */
  const images = {};
  for (const path of [...new Set([definition, data].flatMap(assetPathsIn))].sort()) {
    const file = join(FORMS_DIRECTORY, path);
    if (await isFile(file)) images[path] = sha256Of(await readFile(file));
  }
  return {
    // 整形だけの違いで変わらないよう、読んだ後の値で比べる。
    data: sha256Of(JSON.stringify(data)),
    images,
    fonts: sha256Of(JSON.stringify(fonts)),
    dpi: BASELINE_DPI,
  };
}

/**
 * 帳票定義か印字データの中の、画像の場所になりうる文字。本当に画像かは、ファイルがあるかで決める
 * （印字データの項目が画像かどうかは、参照する部品を見ないと分からないため）。
 *
 * @param {unknown} value 帳票定義か印字データの値
 * @returns {string[]}
 */
function assetPathsIn(value) {
  if (typeof value === 'string') return /\.\w+$/.test(value) && isAssetPath(value) ? [value] : [];
  if (typeof value !== 'object' || value === null) return [];
  return Object.values(value).flatMap(assetPathsIn);
}

/**
 * @param {string} file ファイル
 * @returns {Promise<boolean>} あるか
 */
function isFile(file) {
  return access(file).then(
    () => true,
    () => false,
  );
}
