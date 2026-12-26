// 帳票をブラウザと Java の両方か片方で描き、基準と同じ形（baselines.mjs）で書き出す。承認する候補を作るのと、承認済みの基準と
// 比べるのに使う。
import { spawnSync } from 'node:child_process';
import { access, mkdir, readdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { isAssetPath, renderTraceSchema } from '@paperloom/core';
import {
  conditionProblems,
  imageProblems,
  pageImageName,
  sha256Of,
  writeBaseline,
} from './baselines.mjs';
import { commandFailureOf } from './command-failure.mjs';
import { readRenderTrace, renderFormPage } from './form-page.mjs';
import { loadDefinition } from './form-tests.mjs';
import { browserErrorsOf, isUndrawn, issueText } from './issue-text.mjs';
import { renderInJava } from './java-renderer.mjs';
import { pdfPageCount } from './page-diff.mjs';

/** ページ画像の解像度。ラベルの細かい文字も見分けられ、全帳票で 20MB ほどに収まる値。 */
export const BASELINE_DPI = 150;

/** @typedef {import('./form-cases.mjs').CompareCase} CompareCase */

/**
 * @typedef {object} RendererContext 描くのに要るもの。すべての組で使い回す
 * @property {{ page: import('playwright-core').Page, url: string }} [browser] Chrome のページと、帳票を描く画面の URL。
 *   ブラウザで描かないときは省略する
 * @property {{ classpath: string, fonts: string }} [java] java コマンドのクラスパスと、書体（TTF）のフォルダ。
 *   Java で描かないときは省略する
 * @property {string} formsDirectory 帳票の一覧（catalog.json）のあるフォルダ。画像の相対パスの起点
 * @property {import('./measurement.mjs').Environment} environment 描く環境
 */

/**
 * 帳票を描き、結果をフォルダに書き出す。ページ画像は Java の PDF から作り、Java で描かないときだけブラウザの PDF から作る
 * （ブラウザの文字の縁は Chrome の版で変わるため。ADR 0011）。
 *
 * @param {RendererContext} context 描くのに要るもの
 * @param {CompareCase} testCase 描く組
 * @param {string} directory 書き出すフォルダ。先に空にする
 * @returns {Promise<string[]>} 部品は描けたが、確認が必要なエラー（書体にない文字など）。合否には関わらない
 * @throws {Error} 描けないとき・描けなかった部品があるとき・ブラウザと Java のページ数が違うとき。後の2つの場合は、確認できるように PDF・記録・ページ画像を残す
 * @example await renderBaseline(context, testCase, 'output/baselines/itemLabel-v2-batch')
 */
export async function renderBaseline(context, testCase, directory) {
  await rm(directory, { recursive: true, force: true });
  await mkdir(directory, { recursive: true });
  const definition = await loadDefinition(testCase.definition);
  const outputs = [
    ...(context.browser === undefined
      ? []
      : [await traceInBrowser(context.browser, testCase, directory)]),
    ...(context.java === undefined ? [] : [await traceInJava(context, testCase, directory)]),
  ];
  const imageSource = outputs.at(-1);
  if (imageSource === undefined) throw new Error('描く方法（ブラウザか Java）が選ばれていません');
  const pages = pdfPageCount(imageSource.pdfFile);
  await writePageImages(imageSource.pdfFile, directory, pages);
  // 基準の形で書き出す前に止める。描けなかった部品のある結果を、合格や、承認できる候補にしないため。
  const undrawn = errorTexts(outputs, isUndrawn);
  if (undrawn.length > 0) throw new Error(`描けなかった部品があります：${undrawn.join('、')}`);
  const mismatches = pageCountProblems(
    outputs.map(({ renderer, pdfFile }) => ({ renderer, pages: pdfPageCount(pdfFile) })),
  );
  if (mismatches.length > 0) throw new Error(mismatches.join('、'));
  const { chrome, java, poppler, fonts } = context.environment;
  const { form, dataset } = testCase;
  const info = {
    ...{ form, version: definition.version, dataset, paper: definition.paper, pages },
    conditions: await conditionsOf(testCase, fonts, context.formsDirectory),
    environment: { chrome, java, poppler },
  };
  const traces = outputs.map(({ trace }) => renderTraceSchema.parse(trace));
  await writeBaseline(directory, info, definition, traces);
  return errorTexts(outputs, (text) => !isUndrawn(text));
}

/**
 * 描画によるページ数の違い。流し込みの帳票では、ブラウザの記録にページ数がなく、基準のページ数と画像は Java のものなので、
 * ブラウザの PDF だけに増えた空白のページなどは、ここで比べないと見つからない。
 *
 * @param {readonly { renderer: string, pages: number }[]} outputs 描画の種類と、PDF のページ数
 * @returns {string[]} 違いの説明。なければ空
 * @example pageCountProblems([{ renderer: 'ブラウザ', pages: 2 }, { renderer: 'Java', pages: 1 }])
 */
export function pageCountProblems(outputs) {
  if (new Set(outputs.map(({ pages }) => pages)).size <= 1) return [];
  const counts = outputs.map(({ renderer, pages }) => `${renderer} ${pages}`);
  return [`ページ数が、描画によって違います：${counts.join('・')}`];
}

/**
 * @param {readonly { renderer: string, errors: readonly string[] }[]} outputs 描いた結果
 * @param {(text: string) => boolean} isIncluded 含めるエラーか
 * @returns {string[]} 描画の種類を付けたエラー
 */
function errorTexts(outputs, isIncluded) {
  return outputs.flatMap(({ renderer, errors }) =>
    errors.filter(isIncluded).map((text) => `${renderer} ${text}`),
  );
}

/**
 * @param {NonNullable<RendererContext['browser']>} browser
 * @param {CompareCase} testCase 描く組
 * @param {string} directory 書き出すフォルダ
 * @returns {Promise<{ renderer: string, pdfFile: string, trace: unknown, errors: string[] }>} 描画の種類、PDF と描画の記録、描画のエラー
 */
async function traceInBrowser({ page, url }, testCase, directory) {
  const { issues, loadError, pdf } = await renderFormPage(page, `${url}?${testCase.query}&trace=1`);
  if (pdf === undefined) {
    const reasons = issues.map(issueText);
    throw new Error(`ブラウザで描けません：${loadError || reasons.join('、')}`);
  }
  const pdfFile = join(directory, 'browser.pdf');
  await writeFile(pdfFile, pdf);
  const errors = browserErrorsOf(issues);
  return { renderer: 'ブラウザ', pdfFile, trace: await readRenderTrace(page), errors };
}

/**
 * @param {RendererContext} context 描くのに要るもの
 * @param {CompareCase} testCase 描く組
 * @param {string} directory 書き出すフォルダ
 * @returns {Promise<{ renderer: string, pdfFile: string, trace: unknown, errors: string[] }>} 描画の種類、PDF と描画の記録、描画のエラー
 */
async function traceInJava({ java, formsDirectory }, testCase, directory) {
  if (java === undefined) throw new Error('Java で描く準備がありません');
  const [pdfFile, trace] = [join(directory, 'java.pdf'), join(directory, 'java.trace.json')];
  const { errors } = renderInJava(java.classpath, {
    definition: testCase.definition,
    data: testCase.data,
    file: pdfFile,
    fonts: java.fonts,
    assets: formsDirectory,
    trace,
  });
  return {
    ...{ renderer: 'Java', pdfFile, errors },
    trace: JSON.parse(await readFile(trace, 'utf8')),
  };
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
 * @param {string} formsDirectory 画像の相対パスの起点
 * @returns {Promise<import('./baselines.mjs').BaselineConditions>}
 * @example await conditionsOf(testCase, environment.fonts, 'samples')
 */
export async function conditionsOf(testCase, fonts, formsDirectory) {
  const data = JSON.parse(await readFile(testCase.data, 'utf8'));
  const definition = await loadDefinition(testCase.definition);
  /** @type {Record<string, string>} */
  const images = {};
  for (const path of [...new Set([definition, data].flatMap(assetPathsIn))].sort()) {
    const file = join(formsDirectory, path);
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

/**
 * 候補を承認できない理由。描いた後に帳票定義やデータが変わった候補は、見て確かめたものと違うので承認しない。ページ画像が
 * 欠けた候補は、承認しても次の比較に使えないので承認しない。
 *
 * @param {CompareCase} testCase 組
 * @param {import('./baselines.mjs').Baseline | undefined} candidate 候補
 * @param {Readonly<Record<string, string>>} fonts 書体のハッシュ
 * @param {string} formsDirectory 画像の相対パスの起点
 * @returns {Promise<string[]>} 承認できない理由。なければ空
 */
export async function refusalReasons(testCase, candidate, fonts, formsDirectory) {
  if (candidate === undefined)
    return ['候補がありません（先に create か compare を実行してください）'];
  const definition = await loadDefinition(testCase.definition);
  const isSameDefinition = JSON.stringify(definition) === JSON.stringify(candidate.definition);
  const problems = conditionProblems(
    candidate.info.conditions,
    await conditionsOf(testCase, fonts, formsDirectory),
  );
  return [
    ...(isSameDefinition ? [] : ['候補を描いた後に、帳票定義が変わっています']),
    ...problems.map((problem) => problem.replace('承認した', '候補を描いた')),
    ...(await imageProblems(candidate)),
  ];
}
