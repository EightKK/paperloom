// 描画に必要なものがそろっているかの確認。
import { stat } from 'node:fs/promises';
import { CONFIG_FILE_NAME, fontsOf, loadSettings, RENDERERS } from '../config.mjs';
import { checkEnvironment, describeCheck } from '../environment.mjs';
import { EXIT_CODES } from '../errors.mjs';
import { parseCommandArguments, resolveArgumentPath } from '../lib/arguments.mjs';

/** @type {import('../main.mjs').Command} */
export const doctor = {
  usage: 'paperloom doctor [--config <設定ファイル>] [--fonts <フォルダ>] [--json]',
  async run(argv, { print }) {
    const options = /** @type {const} */ ({
      config: { type: 'string' },
      fonts: { type: 'string' },
    });
    const { values } = parseCommandArguments(argv, options, 0);
    // 設定を書く前にも調べられるように、設定ファイルがなければ、両方の描画に必要なものを調べる。
    const hasConfig =
      values.config !== undefined ||
      (await stat(resolveArgumentPath(CONFIG_FILE_NAME)).catch(() => undefined)) !== undefined;
    const requirements = hasConfig
      ? await loadSettings(values)
      : { renderers: RENDERERS, fonts: fontsOf(values.fonts, undefined, resolveArgumentPath('.')) };
    const checks = await checkEnvironment(requirements);
    print(`使う描画：${requirements.renderers.join('・')}`);
    checks.forEach((check) => print(describeCheck(check)));
    const isOk = checks.every(({ ok }) => ok);
    return {
      exitCode: isOk ? EXIT_CODES.ok : EXIT_CODES.dependency,
      result: { renderers: requirements.renderers, checks },
    };
  },
};
