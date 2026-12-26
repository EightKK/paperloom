// 帳票定義と印字データの検証。描画はしないので、Chrome も Java も使わない。
import { stat } from 'node:fs/promises';
import {
  formatIssueReport,
  reportsWithProblems,
  validateCatalogFiles,
  validateFiles,
} from '@paperloom/core/cli';
import { loadSettings } from '../config.mjs';
import { EXIT_CODES, SettingsError } from '../errors.mjs';
import {
  numberOption,
  parseCommandArguments,
  resolveArgumentPath,
  UsageError,
} from '../lib/arguments.mjs';
import { relativePath } from '../report.mjs';
import { hasErrors } from '../validation.mjs';

const usage =
  'paperloom validate [<帳票定義> [<印字データ>]] [--config <設定ファイル>] [--lint [--dpi <数>] [--min-font-pt <数>] [--monochrome]] [--json]';

/**
 * @param {readonly string[]} argv
 * @returns {{ targets: string[], config: string | undefined, lint: import('@paperloom/core').LintOptions | undefined }}
 */
function parse(argv) {
  const { values, positionals } = parseCommandArguments(
    argv,
    {
      config: { type: 'string' },
      lint: { type: 'boolean' },
      dpi: { type: 'string' },
      'min-font-pt': { type: 'string' },
      monochrome: { type: 'boolean' },
    },
    2,
  );
  if (values.config !== undefined && positionals.length > 0) {
    throw new UsageError('--config と帳票定義のファイルは、同時に指定できません');
  }
  const criteria = [values.dpi, values['min-font-pt'], values.monochrome];
  if (values.lint !== true && criteria.some((value) => value !== undefined)) {
    throw new UsageError(
      '--dpi・--min-font-pt・--monochrome は点検の基準です。--lint も指定してください',
    );
  }
  const lint = {
    dpi: numberOption(values.dpi, '--dpi', { min: Number.MIN_VALUE }),
    minFontPt: numberOption(values['min-font-pt'], '--min-font-pt', { min: Number.MIN_VALUE }),
    isMonochrome: values.monochrome === true,
  };
  return {
    targets: positionals.map((file) => resolveArgumentPath(file)),
    config: values.config,
    lint: values.lint === true ? lint : undefined,
  };
}

/** @type {import('../main.mjs').Command} */
export const validate = {
  usage,
  async run(argv, { print }) {
    const { targets, config, lint } = parse(argv);
    const target = targets[0] ?? (await loadSettings({ config })).catalog;
    // ないファイルは、帳票の誤りではなく引数か設定の誤りにする。
    for (const file of targets.length === 0 ? [target] : targets) {
      if (!(await stat(file).catch(() => undefined))?.isFile()) {
        throw new SettingsError(`ファイルがありません：${file}`);
      }
    }
    const reports =
      targets.length === 0
        ? await validateCatalogFiles(target, lint)
        : await validateFiles(target, targets[1], lint);
    const base = resolveArgumentPath('.');
    const files = reports.map((report) => ({ ...report, file: relativePath(base, report.file) }));
    print(formatIssueReport(reportsWithProblems(files), files.length));
    const exitCode = reports.some(hasErrors) ? EXIT_CODES.failed : EXIT_CODES.ok;
    return { exitCode, result: { files } };
  },
};
