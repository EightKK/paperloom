// 帳票定義から作った試験データの検査。行数の境界・長い文字・条件の分岐などを描いて確かめる。
import { DEFAULT_SAMPLE_SEED } from '@paperloom/core';
import { loadSettings } from '../config.mjs';
import { requireEnvironment } from '../environment.mjs';
import { parseCommandArguments, UsageError } from '../lib/arguments.mjs';
import { checkStep, finishChecks } from '../report.mjs';
import { checkSamples, loadSampleForms } from '../sample-tests.mjs';

const OPTIONS = /** @type {const} */ ({
  config: { type: 'string' },
  only: { type: 'string', multiple: true },
  seed: { type: 'string' },
  fonts: { type: 'string' },
  out: { type: 'string' },
});

/**
 * @param {string | undefined} text --seed の値
 * @returns {number}
 */
function seedOf(text) {
  if (text === undefined) return DEFAULT_SAMPLE_SEED;
  const seed = Number(text);
  if (/^\d+$/.test(text) && Number.isSafeInteger(seed)) return seed;
  throw new UsageError(`--seed には 0 以上の整数を指定してください（${text}）`);
}

/** @type {import('../main.mjs').Command} */
export const sampleTest = {
  usage:
    'paperloom sample-test [--config <設定ファイル>] [--only <帳票の id か <id>-v<版>>]... [--seed <番号>] [--fonts <フォルダ>] [--out <フォルダ>] [--json]',
  async run(argv, io) {
    const { values } = parseCommandArguments(argv, OPTIONS, 0);
    const seed = seedOf(values.seed);
    const loaded = await loadSettings(values);
    // ほかのコマンドの描画結果と混ざらないようにする。
    const settings = { ...loaded, output: `${loaded.output}/samples` };
    const forms = await loadSampleForms(settings, values.only ?? []);
    await requireEnvironment(settings);
    const results = await checkSamples(settings, forms, seed, io.progress);
    return finishChecks({ steps: [checkStep('sample', results)], ...settings }, io);
  },
};
