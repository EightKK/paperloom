// 期待値の検査。期待値ファイルのある組だけを描いて比べる。
import { caseNameOf, checkTests, loadCases, loadTests, renderCases } from '../checks.mjs';
import { loadSettings } from '../config.mjs';
import { requireEnvironment } from '../environment.mjs';
import { parseCommandArguments } from '../lib/arguments.mjs';
import { checkStep, finishChecks } from '../report.mjs';

const OPTIONS = /** @type {const} */ ({
  config: { type: 'string' },
  only: { type: 'string', multiple: true },
  fonts: { type: 'string' },
  out: { type: 'string' },
  'show-values': { type: 'boolean' },
});

/** @type {import('../main.mjs').Command} */
export const test = {
  usage:
    'paperloom test [--config <設定ファイル>] [--only <期待値ファイルの名前か帳票の id>]... [--show-values] [--fonts <フォルダ>] [--out <フォルダ>] [--json]',
  async run(argv, io) {
    const { values } = parseCommandArguments(argv, OPTIONS, 0);
    const settings = await loadSettings(values);
    const tests = await loadTests(settings, values.only ?? []);
    const names = new Set(tests.map(caseNameOf));
    const cases = (await loadCases(settings, [])).filter(({ name }) => names.has(name));
    await requireEnvironment(settings);
    const rendered = await renderCases(settings, cases, io.progress);
    const results = checkTests(tests, rendered, values['show-values'] === true);
    const steps = [checkStep('render', rendered), checkStep('test', results)];
    return finishChecks({ steps, ...settings }, io);
  },
};
