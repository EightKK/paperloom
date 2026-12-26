// 検証・描画・期待値の検査・承認済みの描画結果との比較を、続けて行う。
import { join } from 'node:path';
import {
  checkTests,
  comparePair,
  caseNameOf,
  loadCases,
  loadTests,
  renderCases,
  unlistedResult,
} from '../checks.mjs';
import { loadSettings } from '../config.mjs';
import { checkEnvironment, describeCheck } from '../environment.mjs';
import { EXIT_CODES } from '../errors.mjs';
import { parseCommandArguments } from '../lib/arguments.mjs';
import { unlistedBaselines } from '../lib/baselines.mjs';
import { checkStep, emptyStep, finishChecks } from '../report.mjs';
import { validateForms } from '../validation.mjs';

const OPTIONS = /** @type {const} */ ({
  config: { type: 'string' },
  only: { type: 'string', multiple: true },
  fonts: { type: 'string' },
  out: { type: 'string' },
  'show-values': { type: 'boolean' },
});

/** @typedef {import('../report.mjs').CheckStep} CheckStep */
/** @typedef {import('../checks.mjs').RenderResult} RenderResult */
/** @typedef {import('../config.mjs').Settings} Settings */

/**
 * @param {readonly import('../lib/form-tests.mjs').FormTestCase[] | undefined} tests 期待値ファイル。設定がなければ undefined
 * @param {readonly RenderResult[]} rendered 描いた結果
 * @param {boolean} showsValues 失敗に、印字データの値を含めるか
 * @returns {CheckStep}
 */
function testStep(tests, rendered, showsValues) {
  if (tests === undefined) return emptyStep('test', 'notConfigured', '設定に tests がありません');
  if (tests.length === 0) {
    return emptyStep('test', 'notConfigured', '選んだ帳票の期待値ファイルがありません');
  }
  return checkStep('test', checkTests(tests, rendered, showsValues));
}

/**
 * @param {Settings} settings 設定
 * @param {readonly RenderResult[]} rendered 描いた結果
 * @param {boolean} isAll すべての組を描いたか。一部だけなら、帳票の一覧にない基準は調べない
 * @returns {Promise<CheckStep>}
 */
async function diffStep({ baselines }, rendered, isAll) {
  if (baselines === undefined) {
    return emptyStep('diff', 'notConfigured', '設定に baselines がありません');
  }
  const names = rendered.map(({ name }) => name);
  const unlisted = isAll ? await unlistedBaselines(baselines, names) : [];
  /** @type {import('../checks.mjs').CheckResult[]} */
  const results = unlisted.map((name) => unlistedResult(join(baselines, name)));
  for (const { name, baseline } of rendered) {
    results.push(
      baseline === undefined
        ? { name, status: 'notRun', reason: `${name} を描けませんでした` }
        : await comparePair({
            name,
            approved: join(baselines, name),
            candidate: baseline.directory,
          }),
    );
  }
  return checkStep('diff', results);
}

/**
 * 描画に必要なものが足りないときの結果。検証の結果は残し、描画から後は実行していないことを知らせる。
 *
 * @param {CheckStep} validation 検証の結果
 * @param {Settings} settings 設定
 * @param {readonly import('../environment.mjs').EnvironmentCheck[]} missing 足りないもの
 * @param {import('../report.mjs').CommandOutput} io 出し方
 */
function finishWithoutRendering(validation, settings, missing, io) {
  missing.forEach((check) => io.print(describeCheck(check)));
  const reason = `描画に必要なものが足りません（${missing.map(({ name }) => name).join('・')}）`;
  const names = /** @type {const} */ (['render', 'test', 'diff']);
  const steps = [validation, ...names.map((step) => emptyStep(step, 'notRun', reason))];
  const environment = { missing };
  return finishChecks({ steps, environment, exitCode: EXIT_CODES.dependency, ...settings }, io);
}

/** @type {import('../main.mjs').Command} */
export const verify = {
  usage:
    'paperloom verify [--config <設定ファイル>] [--only <組の名前か帳票の id>]... [--show-values] [--fonts <フォルダ>] [--out <フォルダ>] [--json]',
  async run(argv, io) {
    const { values } = parseCommandArguments(argv, OPTIONS, 0);
    const settings = await loadSettings(values);
    const only = values.only ?? [];
    const cases = await loadCases(settings, only);
    const names = new Set(cases.map(({ name }) => name));
    const allTests = settings.tests === undefined ? undefined : await loadTests(settings, []);
    const tests = allTests?.filter((test) => names.has(caseNameOf(test)));
    const { results, blocked } = await validateForms(settings, cases);
    const validation = checkStep('validate', results);
    const missing = (await checkEnvironment(settings)).filter(({ ok }) => !ok);
    if (missing.length > 0) return finishWithoutRendering(validation, settings, missing, io);
    const rendered = await renderCases(settings, cases, io.progress, blocked);
    const steps = [
      validation,
      checkStep('render', rendered),
      testStep(tests, rendered, values['show-values'] === true),
      await diffStep(settings, rendered, only.length === 0),
    ];
    return finishChecks({ steps, ...settings }, io);
  },
};
