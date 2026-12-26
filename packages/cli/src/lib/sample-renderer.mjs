// 自動で作った試験データを、ブラウザと Java で描いて確かめる。件数が多いので、並行して動かす。
import { spawn } from 'node:child_process';
import { readFile, writeFile } from 'node:fs/promises';
import { availableParallelism } from 'node:os';
import { join } from 'node:path';
import { renderTraceSchema } from '@paperloom/core';
import { countPdfPages } from './chrome.mjs';
import { readRenderTrace, renderFormPage } from './form-page.mjs';
import { issueText } from './issue-text.mjs';
import { renderCommandArguments } from './java-renderer.mjs';
import { judgeTrace } from './sample-judge.mjs';

/** @typedef {import('./sample-judge.mjs').SampleFinding} SampleFinding */
/** @typedef {import('./baseline-renderer.mjs').RendererContext} RendererContext */

/**
 * @typedef {object} SampleRendering 描く試験データ
 * @property {import('@paperloom/core').FormDefinition} definition 帳票定義
 * @property {string} definitionFile 帳票定義のファイル
 * @property {import('@paperloom/core').ValidSampleCase} sample 試験データ
 * @property {string} dataFile 試験データを書き出したファイル
 * @property {string} query 描く画面の URL の問い合わせ
 * @property {string} file 出力のファイル（拡張子を除く）
 */

/** 画面の診断のうち、描画の記録から上限の有無を見分けて判定するもの。 */
const JUDGED_BY_TRACE = ['render.text_overflow', 'render.row_overflow'];
/** RenderCommand が標準エラーに出す、検証と描画の問題。 */
const JAVA_ISSUE = /^(?:エラー|警告) ([a-z]+\.[a-z_]+) ([^\s（［]*)/;

/**
 * ブラウザで描いて確かめる。
 *
 * @param {NonNullable<RendererContext['browser']>} browser 帳票を描く画面
 * @param {SampleRendering} rendering 描くもの
 * @returns {Promise<SampleFinding[]>} 問題
 * @example await checkInBrowser(context.browser, rendering)
 */
export async function checkInBrowser({ page, url }, { definition, sample, query, file }) {
  const { issues, loadError, pdf } = await renderFormPage(page, `${url}?${query}`);
  const problems = issues
    .filter(({ code }) => !JUDGED_BY_TRACE.includes(code))
    .map((issue) => failure(issueText(issue)));
  if (pdf === undefined) return [failure(`描けません：${loadError}`), ...problems];
  await writeFile(`${file}.browser.pdf`, pdf);
  const trace = renderTraceSchema.parse(await readRenderTrace(page));
  const pages = countPdfPages(pdf);
  // 記録は画面のページの数なので、印刷で増えた空白のページは PDF を数えないと分からない。
  const extra =
    trace.pageCount === null || trace.pageCount === pages
      ? []
      : [failure(`PDF のページ数が違います（帳票 ${trace.pageCount}、PDF ${pages}）`)];
  return [...problems, ...extra, ...judgeTrace(definition, sample, trace)];
}

/**
 * Java で描いて確かめる。
 *
 * @param {NonNullable<RendererContext['java']>} java クラスパスと書体のフォルダ
 * @param {string} assets 画像の相対パスの起点
 * @param {SampleRendering} rendering 描くもの
 * @returns {Promise<SampleFinding[]>} 問題
 * @example await checkInJava(context.java, formsDirectory, rendering)
 */
export async function checkInJava({ classpath, fonts }, assets, rendering) {
  const { definition, definitionFile, dataFile, sample, file } = rendering;
  const trace = `${file}.java.trace.json`;
  const args = renderCommandArguments(classpath, {
    ...{ definition: definitionFile, data: dataFile, file: `${file}.java.pdf` },
    ...{ fonts, assets, trace, labelSkip: sample.labelSkip },
  });
  const { status, stderr } = await runJava(args);
  const lines = stderr.split(/\r?\n/).filter((line) => JAVA_ISSUE.test(line));
  // 印字データの番号とページは試験データごとに違うので除き、同じ問題を1つにまとめられるようにする。
  const problems = lines.map((line) => failure(line.replace(/（印字データ \/.*$/, '')));
  if (status !== 0) return [failure(`描けません：${stderr.trim()}`)];
  const parsed = renderTraceSchema.parse(JSON.parse(await readFile(trace, 'utf8')));
  return [...problems, ...judgeTrace(definition, sample, parsed)];
}

/**
 * Java の検証だけを動かす。
 *
 * @param {NonNullable<RendererContext['java']>} java クラスパスと書体のフォルダ
 * @param {{ definitionFile: string, dataFile: string, directory: string }} files 帳票定義と印字データのファイル
 * @returns {Promise<{ code: string, path: string }[]>} 検証の結果
 * @throws {Error} 検証の結果ではない理由で終わったとき
 * @example await validateInJava(context.java, { definitionFile, dataFile, directory })
 */
export async function validateInJava({ classpath, fonts }, files) {
  const { definitionFile: definition, dataFile: data, directory } = files;
  const file = join(directory, 'invalid.pdf');
  const args = renderCommandArguments(classpath, {
    ...{ definition, data, file, fonts, assets: directory },
  });
  const { status, stderr } = await runJava([...args, '--check']);
  const issues = stderr.split(/\r?\n/).flatMap((line) => {
    const [, code, path] = JAVA_ISSUE.exec(line) ?? [];
    return code === undefined || path === undefined ? [] : [{ code, path }];
  });
  if (status !== 0 && issues.length === 0) {
    throw new Error(`Java で検証できません：${stderr.trim()}`);
  }
  return issues;
}

/**
 * 同時に動かす数を limit までに抑える。使い回すもの（Chrome のページなど）は、空いているものを main に渡す。
 *
 * @template R
 * @param {readonly R[]} resources 使い回すもの。この数だけ同時に動かす
 * @returns {<T>(main: (resource: R) => Promise<T>) => Promise<T>}
 * @example const withPage = createPool(pages); await withPage((page) => page.goto(url));
 */
export function createPool(resources) {
  const idle = [...resources];
  /** @type {(() => void)[]} */
  const waiting = [];
  return async (main) => {
    while (idle.length === 0)
      await new Promise((resolve) => waiting.push(() => resolve(undefined)));
    const resource = /** @type {any} */ (idle.pop());
    try {
      return await main(resource);
    } finally {
      idle.push(resource);
      waiting.shift()?.();
    }
  };
}

/** 同時に動かす Java の数。Chrome と CLI の分の CPU を1つ残す。 */
export const JAVA_WORKERS = Math.max(1, availableParallelism() - 1);
/** 同時に描く Chrome のページの数。 */
export const BROWSER_PAGES = Math.min(2, availableParallelism());

/** 1つの帳票を描いてすぐ終わるので、速く動くまでの準備を減らし、CPU を使いすぎないようにする。 */
const SHORT_RUN_OPTIONS = ['-XX:TieredStopAtLevel=1', '-XX:+UseSerialGC'];

/**
 * @param {readonly string[]} args
 * @returns {Promise<{ status: number | null, stderr: string }>}
 */
function runJava(args) {
  return new Promise((resolve, reject) => {
    const child = spawn('java', [...SHORT_RUN_OPTIONS, ...args], {
      stdio: ['ignore', 'ignore', 'pipe'],
    });
    let stderr = '';
    child.stderr.setEncoding('utf8').on('data', (/** @type {string} */ text) => (stderr += text));
    child.on('error', reject);
    child.on('close', (status) => resolve({ status, stderr }));
  });
}

/** @param {string} message @returns {SampleFinding} */
function failure(message) {
  return { isFailure: true, message };
}
