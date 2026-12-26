// 描画結果の承認。人がページ画像を見て、正しいと確認した後にだけ使う。比べただけで承認済みの結果が変わらないように、
// ほかのコマンドからは呼ばない。
import { join } from 'node:path';
import { loadCases } from '../checks.mjs';
import { loadSettings } from '../config.mjs';
import { requireEnvironment } from '../environment.mjs';
import { EXIT_CODES, SettingsError } from '../errors.mjs';
import { parseCommandArguments, UsageError } from '../lib/arguments.mjs';
import { refusalReasons } from '../lib/baseline-renderer.mjs';
import { approveCandidate, readBaseline } from '../lib/baselines.mjs';
import { readEnvironment } from '../lib/measurement.mjs';

const OPTIONS = /** @type {const} */ ({
  config: { type: 'string' },
  only: { type: 'string', multiple: true },
  all: { type: 'boolean' },
  fonts: { type: 'string' },
  out: { type: 'string' },
});

/** @type {import('../main.mjs').Command} */
export const approve = {
  usage:
    'paperloom approve (--only <組の名前か帳票の id>... | --all) [--config <設定ファイル>] [--fonts <フォルダ>] [--out <フォルダ>] [--json]',
  async run(argv, { print }) {
    const { values } = parseCommandArguments(argv, OPTIONS, 0);
    const only = values.only ?? [];
    if ((values.all === true) === only.length > 0) {
      throw new UsageError('--only か --all のどちらか1つを指定してください');
    }
    const settings = await loadSettings(values);
    const { baselines, output, formsDirectory, renderers } = settings;
    if (baselines === undefined) {
      throw new SettingsError('設定に、承認済みの描画結果のフォルダ（baselines）がありません');
    }
    const cases = await loadCases(settings, only);
    const usesJava = renderers.includes('java');
    // 書体が足りないまま承認すると、書体のハッシュを比べられない。
    if (usesJava) await requireEnvironment({ ...settings, renderers: ['java'] });
    const { fonts } = await readEnvironment(undefined, usesJava ? settings.fonts : undefined);
    const results = [];
    for (const formCase of cases) {
      const { name } = formCase;
      const candidate = join(output, name);
      const reasons = await refusalReasons(
        formCase,
        await readBaseline(candidate),
        fonts,
        formsDirectory,
      );
      if (reasons.length === 0) await approveCandidate(candidate, join(baselines, name));
      results.push({
        name,
        approved: reasons.length === 0,
        ...(reasons.length === 0 ? {} : { reasons }),
      });
      print(reasons.length === 0 ? `承認 ${name}` : `NG   ${name}：${reasons.join('、')}`);
    }
    const isOk = results.every(({ approved }) => approved);
    return { exitCode: isOk ? EXIT_CODES.ok : EXIT_CODES.failed, result: { results } };
  },
};
