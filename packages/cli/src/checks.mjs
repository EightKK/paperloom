// 描画・期待値・承認済みの描画結果との比較の検査。render・test・diff・verify が、同じ検査を組み合わせて使う。
import { basename, join } from 'node:path';
import { validateCatalog } from '@paperloom/core';
import { checkFormTest, formatFormTestFailure } from '@paperloom/testing';
import { readJsonFile } from './config.mjs';
import { SettingsError } from './errors.mjs';
import { compareWithBaseline, describeComparison } from './lib/baseline-compare.mjs';
import { renderBaseline } from './lib/baseline-renderer.mjs';
import { readBaseline } from './lib/baselines.mjs';
import { listCompareCases, selectCases } from './lib/form-cases.mjs';
import { loadFormTests } from './lib/form-tests.mjs';
import { queryOf, withRenderSession } from './session.mjs';

/** @typedef {import('./config.mjs').Settings} Settings */
/** @typedef {import('./lib/form-cases.mjs').CompareCase} FormCase */
/** @typedef {import('./lib/form-tests.mjs').FormTestCase} FormTestCase */
/** @typedef {import('./lib/baselines.mjs').Baseline} Baseline */

/**
 * @typedef {object} CheckResult 1件の検査の結果
 * @property {string} name 組か期待値ファイルの名前
 * @property {'passed' | 'failed' | 'notRun'} status 合格・不合格・実行していない
 * @property {string} [reason] 不合格か、実行していない理由
 * @property {string[]} [details] 違いの一覧
 * @property {string[]} [notes] 合否に関わらない知らせ
 * @property {string} [directory] 成果物のフォルダ
 */

/** @typedef {CheckResult & { baseline?: Baseline | undefined }} RenderResult 描いた結果。baseline は、描けたときだけある */

/**
 * 設定の誤りとして扱う処理を動かす。帳票の一覧や期待値ファイルの誤りは、検査の不合格ではなく設定の誤りにする。
 *
 * @template T
 * @param {() => T | Promise<T>} main
 * @returns {Promise<T>}
 */
async function asSettings(main) {
  try {
    return await main();
  } catch (error) {
    if (error instanceof SettingsError) throw error;
    throw new SettingsError(error instanceof Error ? error.message : String(error));
  }
}

/**
 * 帳票の一覧を読む。
 *
 * @param {Settings} settings 設定
 * @returns {Promise<import('@paperloom/core').Catalog>}
 * @throws {SettingsError} 読めない・誤りがあるとき
 * @example (await readCatalog(settings)).forms
 */
export async function readCatalog({ catalog }) {
  const parsed = validateCatalog(await readJsonFile(catalog, '帳票の一覧'));
  if (parsed.ok) return parsed.value;
  const problems = parsed.issues.map(({ code, path, message }) => `  ${code} ${path} ${message}`);
  throw new SettingsError(`帳票の一覧 ${catalog} に誤りがあります\n${problems.join('\n')}`);
}

/**
 * 帳票の一覧から、描く組を作る。
 *
 * @param {Settings} settings 設定
 * @param {readonly string[]} only 組の名前か帳票の id（空ならすべて）
 * @returns {Promise<FormCase[]>}
 * @throws {SettingsError} 一覧に誤りがある・対象がないとき
 * @example await loadCases(settings, ['itemLabel'])
 */
export async function loadCases(settings, only) {
  const { formsDirectory } = settings;
  const catalog = await readCatalog(settings);
  return asSettings(() =>
    selectCases(listCompareCases(catalog, formsDirectory, []), only).map((item) => ({
      ...item,
      query: queryOf(formsDirectory, item),
    })),
  );
}

/**
 * 期待値ファイルを読む。
 *
 * @param {Settings} settings 設定
 * @param {readonly string[]} only 期待値ファイルの名前か帳票の id（空ならすべて）
 * @returns {Promise<FormTestCase[]>}
 * @throws {SettingsError} 設定にない・形の誤りがある・対象がないとき
 * @example await loadTests(settings, [])
 */
export async function loadTests({ tests, catalog }, only) {
  if (tests === undefined)
    throw new SettingsError('設定に、期待値ファイルのフォルダ（tests）がありません');
  return asSettings(() => loadFormTests(tests, catalog, only));
}

/**
 * 期待値ファイルが指す組の名前。
 *
 * @param {FormTestCase} testCase 期待値ファイル
 * @returns {string}
 * @example caseNameOf(testCase) // 'itemLabel-v2-batch'
 */
export function caseNameOf({ test: { form, version, dataset } }) {
  return `${form}-v${version}-${dataset}`;
}

/**
 * 組を描き、出力先に PDF・描画の記録・ページ画像を書き出す。
 *
 * @param {Settings} settings 設定
 * @param {readonly FormCase[]} cases 描く組
 * @param {(line: string) => void} progress 進捗の出し方
 * @param {ReadonlyMap<string, string>} [blocked] 描かない組の名前と理由
 * @returns {Promise<RenderResult[]>}
 * @example await renderCases(settings, cases, console.error)
 */
export async function renderCases(settings, cases, progress, blocked = new Map()) {
  if (cases.every(({ name }) => blocked.has(name))) {
    return cases.map(({ name }) => ({ name, status: 'notRun', reason: blocked.get(name) ?? '' }));
  }
  return withRenderSession(settings, async (context) => {
    /** @type {RenderResult[]} */
    const results = [];
    for (const [index, formCase] of cases.entries()) {
      const { name } = formCase;
      const reason = blocked.get(name);
      if (reason !== undefined) {
        results.push({ name, status: 'notRun', reason });
        continue;
      }
      progress(`描画 ${index + 1}／${cases.length}：${name}`);
      results.push(await renderCase(context, formCase, join(settings.output, name)));
    }
    return results;
  });
}

/**
 * 1つの組を描く。
 *
 * @param {import('./session.mjs').RendererContext} context 描くのに必要なもの
 * @param {FormCase} formCase 描く組
 * @param {string} directory 書き出すフォルダ
 * @returns {Promise<RenderResult>}
 * @example await renderCase(context, formCase, 'output/itemLabel-v2-batch')
 */
export async function renderCase(context, formCase, directory) {
  const { name } = formCase;
  try {
    const notes = await renderBaseline(context, formCase, directory);
    const baseline = await readBaseline(directory);
    return { name, status: 'passed', directory, baseline, ...(notes.length > 0 && { notes }) };
  } catch (error) {
    return { name, status: 'failed', reason: messageOf(error), directory };
  }
}

/**
 * 描いた結果を、期待値と比べる。
 *
 * @param {readonly FormTestCase[]} tests 期待値ファイル
 * @param {readonly RenderResult[]} rendered 描いた結果
 * @param {boolean} disclosesValues 失敗に、印字データの値を含めるか
 * @returns {CheckResult[]}
 * @example checkTests(tests, rendered, false)
 */
export function checkTests(tests, rendered, disclosesValues) {
  return tests.map((testCase) => {
    const { name, test } = testCase;
    const render = rendered.find((result) => result.name === caseNameOf(testCase));
    if (render?.baseline === undefined) {
      return { name, status: 'notRun', reason: `${caseNameOf(testCase)} を描けませんでした` };
    }
    const { definition, traces } = render.baseline;
    const results = traces.map((trace) =>
      checkFormTest({ test, definition, trace, disclosesValues }),
    );
    const details = results.flatMap(({ failures }) => failures).map(formatFormTestFailure);
    if (details.length > 0) {
      return { name, status: 'failed', reason: `期待値と違うところ ${details.length} 件`, details };
    }
    return { name, ...unmeasuredResult(results, traces) };
  });
}

/**
 * ブラウザでは測れない検査（内容が流れる帳票のページと位置）は、Java の記録で確かめる。Java で描いていないなら、
 * 確かめていないものがあるので合格にしない。
 *
 * @param {readonly { unmeasured: number }[]} results 記録ごとの結果
 * @param {readonly { renderer: string }[]} traces 記録
 * @returns {Omit<CheckResult, 'name'>}
 */
function unmeasuredResult(results, traces) {
  const count = results.reduce((sum, { unmeasured }) => sum + unmeasured, 0);
  if (count === 0) return { status: 'passed' };
  if (traces.some(({ renderer }) => renderer === 'java')) {
    return { status: 'passed', notes: [`ブラウザでは測れず、Java だけで確かめた検査 ${count} 件`] };
  }
  const reason = `ブラウザでは測れない検査が ${count} 件あります。設定の renderers に java を加えてください`;
  return { status: 'failed', reason };
}

/**
 * @typedef {object} BaselinePair 比べる描画結果の組
 * @property {string} name 結果に出す名前
 * @property {string} approved 承認済みの描画結果のフォルダ
 * @property {string} candidate 今の描画結果のフォルダ
 */

/**
 * 描画結果を、承認済みのものと比べる。
 *
 * @param {BaselinePair} pair 比べる組
 * @param {import('@paperloom/testing').ChangePlan} [plan] 変えてよいところ
 * @returns {Promise<CheckResult>}
 * @example await comparePair({ name: 'itemLabel-v2-batch', approved: 'approved/…', candidate: 'output/…' })
 */
export async function comparePair({ name, approved, candidate }, plan) {
  try {
    const [before, after] = [await readBaseline(approved), await readBaseline(candidate)];
    if (after === undefined) {
      return { name, status: 'failed', reason: `今の描画結果がありません：${candidate}` };
    }
    const directory = candidate;
    if (before === undefined) {
      const reason =
        '承認済みの描画結果がありません（画像を確認してから、approve で承認してください）';
      return { name, status: 'failed', reason, directory };
    }
    const comparison = await compareWithBaseline(before, after, plan);
    if (comparison.ok) return { name, status: 'passed', notes: comparison.notes, directory };
    const details = describeComparison(comparison);
    return { name, status: 'failed', reason: '承認した結果と違います', details, directory };
  } catch (error) {
    return { name, status: 'failed', reason: messageOf(error), directory: candidate };
  }
}

/**
 * 帳票の一覧にない、承認済みの描画結果。帳票を一覧から外すと比べられなくなるのに、合格と表示しないようにする。
 *
 * @param {string} directory 承認済みの描画結果のフォルダ
 * @returns {CheckResult}
 */
export function unlistedResult(directory) {
  const reason =
    '帳票の一覧にない、承認済みの描画結果です（帳票を一覧から外したときは、このフォルダも削除してください）';
  return { name: basename(directory), status: 'failed', reason, directory };
}

/**
 * @param {unknown} error
 * @returns {string}
 */
function messageOf(error) {
  return error instanceof Error ? error.message : String(error);
}
