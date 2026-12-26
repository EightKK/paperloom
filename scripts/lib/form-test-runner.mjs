// 期待値ファイル（FormTestCase）の帳票をブラウザと Java で描き、描画の記録を期待値と比べる。
// form-test（作例が期待値どおりか）と form-test-mutations（わざと誤らせた帳票を見つけるか）が使う。
import { readFile, writeFile } from 'node:fs/promises';
import { basename, dirname } from 'node:path';
import { renderTraceSchema } from '@paperloom/core';
import { checkFormTest } from '@paperloom/testing';
import { withAppInChrome } from '../../packages/cli/src/lib/chrome.mjs';
import { loadDefinition } from '../../packages/cli/src/lib/form-tests.mjs';
import { renderInJava } from '../../packages/cli/src/lib/java-renderer.mjs';
import { APP_DIRECTORY, FORMS_DIRECTORY } from './sample-app.mjs';
import { readRenderTrace, renderFormPage } from '../../packages/cli/src/lib/form-page.mjs';
import { mountedFileUrl } from '../../packages/cli/src/lib/static-server.mjs';

/** @typedef {import('../../packages/cli/src/lib/form-tests.mjs').FormTestCase} FormTestCase */
/** @typedef {import('@paperloom/testing').FormTestFailure} FormTestFailure */

/**
 * @typedef {object} CaseResult 1つの期待値ファイルの結果
 * @property {string} name 期待値ファイルの名前
 * @property {FormTestFailure[]} failures 期待値と違うところ
 * @property {number} unmeasured ブラウザでは測れず、Java だけで確かめた数
 * @property {string} [error] 描けなかったときの説明
 */

/**
 * @typedef {object} RenderSettings 描くときの指定
 * @property {string} file 書き出すファイル（拡張子を除く）。-browser と -java を付けて、PDF と記録を出す
 * @property {string} fonts Java が使う書体（TTF）のフォルダ
 * @property {string} classpath java コマンドのクラスパス
 */

/**
 * ブラウザで描き、PDF と描画の記録を書き出す。
 *
 * @param {FormTestCase} testCase 描く帳票
 * @param {string} file 書き出すファイル（拡張子を除く）
 * @returns {Promise<unknown>} 描画の記録
 */
async function traceInBrowser(testCase, file) {
  const mounts = {
    '/__test/definition/': dirname(testCase.definitionFile),
    '/__test/data/': dirname(testCase.dataFile),
    '/__test/assets/': FORMS_DIRECTORY,
  };
  const query = new URLSearchParams({
    definition: mountedFileUrl('/__test/definition/', basename(testCase.definitionFile)),
    data: mountedFileUrl('/__test/data/', basename(testCase.dataFile)),
    assets: '/__test/assets/',
    trace: '1',
  });
  return withAppInChrome(APP_DIRECTORY, mounts, async (page, url) => {
    const { issues, loadError, pdf } = await renderFormPage(page, `${url}?${query}`);
    if (pdf === undefined) {
      const reasons = issues.map(({ code, path, message }) => `${code} ${path} ${message}`);
      throw new Error(`ブラウザで描けません：${loadError || reasons.join('、')}`);
    }
    const trace = await readRenderTrace(page);
    await writeFile(`${file}.pdf`, pdf);
    await writeFile(`${file}.trace.json`, `${JSON.stringify(trace)}\n`);
    return trace;
  });
}

/**
 * Java で描き、PDF と描画の記録を書き出す。
 *
 * @param {FormTestCase} testCase 描く帳票
 * @param {string} file 書き出すファイル（拡張子を除く）
 * @param {RenderSettings} settings 描くときの指定
 * @returns {Promise<unknown>} 描画の記録
 */
async function traceInJava(testCase, file, { fonts, classpath }) {
  renderInJava(classpath, {
    definition: testCase.definitionFile,
    data: testCase.dataFile,
    file: `${file}.pdf`,
    fonts,
    assets: FORMS_DIRECTORY,
    trace: `${file}.trace.json`,
  });
  return JSON.parse(await readFile(`${file}.trace.json`, 'utf8'));
}

/**
 * 1つの期待値ファイルを、ブラウザと Java の両方で確かめる。
 *
 * @param {FormTestCase} testCase 期待値と描くファイル
 * @param {RenderSettings} settings 描くときの指定
 * @returns {Promise<CaseResult>} 結果。描けなかったときは error に説明を入れる
 * @example await checkFormTestCase(testCase, { file: 'output/form-test/item-label', fonts, classpath })
 */
export async function checkFormTestCase(testCase, settings) {
  const { name, test } = testCase;
  try {
    const definition = await loadDefinition(testCase.definitionFile);
    const traces = [
      await traceInBrowser(testCase, `${settings.file}-browser`),
      await traceInJava(testCase, `${settings.file}-java`, settings),
    ].map((trace) => renderTraceSchema.parse(trace));
    // 作例の印字データだけを扱うので、値を結果に出す。
    const results = traces.map((trace) =>
      checkFormTest({ test, definition, trace, disclosesValues: true }),
    );
    return {
      name,
      failures: results.flatMap(({ failures }) => failures),
      unmeasured: results.reduce((sum, { unmeasured }) => sum + unmeasured, 0),
    };
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    return { name, failures: [], unmeasured: 0, error: message };
  }
}
