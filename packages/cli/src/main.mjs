// コマンドを選んで動かし、結果と終了コードを出す。
// 終了コード：0 はすべて合格、1 は帳票か期待値の不適合、2 は引数か設定の誤り、3 は依存不足か実行できない
import { approve } from './commands/approve.mjs';
import { diff } from './commands/diff.mjs';
import { doctor } from './commands/doctor.mjs';
import { parts } from './commands/parts.mjs';
import { preview } from './commands/preview.mjs';
import { render } from './commands/render.mjs';
import { resolve } from './commands/resolve.mjs';
import { sampleTest } from './commands/sample-test.mjs';
import { test } from './commands/test.mjs';
import { validate } from './commands/validate.mjs';
import { verify } from './commands/verify.mjs';
import { DependencyError, EXIT_CODES, SettingsError } from './errors.mjs';
import { UsageError } from './lib/arguments.mjs';
import { envelope } from './report.mjs';
import { TOOL } from './tool.mjs';

/**
 * @typedef {object} Command
 * @property {string} usage 使い方
 * @property {(argv: readonly string[], io: import('./report.mjs').CommandOutput) => Promise<import('./report.mjs').CommandOutcome | undefined>} run
 *   コマンドの本体。動き続けるコマンドは undefined を返す
 */

/** @type {ReadonlyMap<string, Command>} */
const COMMANDS = new Map(
  Object.entries({
    ...{ validate, parts, resolve, doctor, render, test, diff, verify, approve, preview },
    'sample-test': sampleTest,
  }),
);

const HELP = [
  `Paperloom ${TOOL.version}`,
  '',
  '使い方：',
  ...[...COMMANDS.values()].map(({ usage }) => `  ${usage}`),
  '',
  '--json を付けると、結果の JSON を標準出力に、そのほかの文を標準エラーに出します。',
  '終了コード：0 すべて合格／1 帳票か期待値の不適合／2 引数か設定の誤り／3 必要なものが足りないか、実行できない',
].join('\n');

/**
 * @param {unknown} error コマンドが投げた例外
 * @param {Command} command 動かしたコマンド
 * @returns {{ exitCode: number, message: string, result: object }}
 */
function failureOf(error, { usage }) {
  const message = error instanceof Error ? error.message : String(error);
  const result = { error: message };
  if (error instanceof SettingsError) return { exitCode: EXIT_CODES.usage, message, result };
  if (error instanceof UsageError) {
    return { exitCode: EXIT_CODES.usage, message: `${message}\n使い方：${usage}`, result };
  }
  if (error instanceof DependencyError) {
    const { checks } = error;
    return { exitCode: EXIT_CODES.dependency, message, result: { ...result, checks } };
  }
  // CLI 自身の誤りは、場所から探せるように、起きた場所も出す。
  const detail = error instanceof Error ? (error.stack ?? message) : message;
  return { exitCode: EXIT_CODES.dependency, message: detail, result };
}

/**
 * CLI を動かす。
 *
 * @param {readonly string[]} argv process.argv.slice(2)
 * @returns {Promise<number | undefined>} 終了コード。動き続けるコマンドでは undefined
 * @example await main(['verify', '--json']) // 0
 */
export async function main([name = '', ...argv]) {
  if (['', '--help', '-h', 'help'].includes(name)) {
    console.log(HELP);
    return name === '' ? EXIT_CODES.usage : EXIT_CODES.ok;
  }
  if (name === '--version') {
    console.log(TOOL.version);
    return EXIT_CODES.ok;
  }
  const command = COMMANDS.get(name);
  if (command === undefined) {
    console.error(`知らないコマンドです：${name}\n\n${HELP}`);
    return EXIT_CODES.usage;
  }
  if (argv.includes('--help') || argv.includes('-h')) {
    console.log(`使い方：${command.usage}`);
    return EXIT_CODES.ok;
  }
  const asJson = argv.includes('--json');
  const print = asJson ? console.error : console.log;
  const rest = argv.filter((argument) => argument !== '--json');
  try {
    const outcome = await command.run(rest, { print, progress: console.error });
    if (outcome === undefined) return undefined;
    if (asJson) writeJson(name, outcome);
    return outcome.exitCode;
  } catch (error) {
    const { exitCode, message, result } = failureOf(error, command);
    console.error(message);
    if (asJson) writeJson(name, { exitCode, result });
    return exitCode;
  }
}

/**
 * @param {string} command コマンドの名前
 * @param {import('./report.mjs').CommandOutcome} outcome 結果
 */
function writeJson(command, { exitCode, result }) {
  console.log(JSON.stringify(envelope(exitCode, { command, ...result }), null, 2));
}
