// 確認用のスクリプト（render-check・print-check・compare-renderers・form-preview）の引数の読み方と、使い方の誤りの扱い。
// 知らないオプション・値のないオプション・多すぎる引数は、何もせずに使い方の誤りにする。
// 書き間違えたオプション（--expect-page など）をファイルとして扱ったり捨てたりすると、
// 確かめたつもりの項目を黙って飛ばし、成功と見誤るため。
// 使い方の誤りの出し方と終了コード（2）、相対パスの起点は、どのスクリプトでもずれないようにここで決める。
import { resolve } from 'node:path';
import { parseArgs } from 'node:util';

/** 使い方の誤り。runCommand が説明と使い方を出して、終了コード 2 で終わる。 */
export class UsageError extends Error {}

/**
 * parseCommandArguments が返す値。オプションの値の型は、受け付けるオプションの指定（options）から決まる。
 *
 * @template {import('node:util').ParseArgsOptionsConfig} T
 * @typedef {ReturnType<typeof parseArgs<{ args: string[], options: T, allowPositionals: true, strict: true }>>} ParsedArguments
 */

/**
 * 引数を読む。
 *
 * @template {import('node:util').ParseArgsOptionsConfig} T
 * @param {readonly string[]} argv process.argv.slice(2)
 * @param {T} options 受け付けるオプション（node:util の parseArgs と同じ形）
 * @param {number} maxPositionals オプションでない引数の数の上限
 * @returns {ParsedArguments<T>} 読んだ値（values と positionals）
 * @throws {UsageError} 知らないオプション・値のないオプション・多すぎる引数があるとき
 * @example parseCommandArguments(['a.json', '--json'], { json: { type: 'boolean' } }, 2)
 */
export function parseCommandArguments(argv, options, maxPositionals) {
  let parsed;
  try {
    parsed = parseArgs({ args: [...argv], options, allowPositionals: true, strict: true });
  } catch (error) {
    throw new UsageError(
      `引数が正しくありません：${error instanceof Error ? error.message : error}`,
    );
  }
  if (parsed.positionals.length > maxPositionals) {
    const extra = parsed.positionals.slice(maxPositionals).join(' ');
    throw new UsageError(`引数が多すぎます：${extra}`);
  }
  return parsed;
}

/**
 * 数のオプションの値を読む。
 *
 * @param {string | undefined} value オプションの値（指定がなければ undefined）
 * @param {string} name オプションの名前（--port など。誤りの説明に使う）
 * @param {{ integer?: boolean, min?: number, max?: number }} range 受け付ける範囲
 * @returns {number | undefined} 読んだ数。指定がなければ undefined
 * @throws {UsageError} 数でない・範囲の外のとき
 * @example numberOption('2', '--expect-pages', { integer: true, min: 1 }) // 2
 */
export function numberOption(
  value,
  name,
  { integer = false, min = -Infinity, max = Infinity } = {},
) {
  if (value === undefined) return undefined;
  const number = value.trim() === '' ? Number.NaN : Number(value);
  const isValid =
    Number.isFinite(number) &&
    (!integer || Number.isInteger(number)) &&
    number >= min &&
    number <= max;
  if (!isValid) {
    const range = [
      Number.isFinite(min) ? `${min} 以上` : '',
      Number.isFinite(max) ? `${max} 以下` : '',
    ].join(' ');
    const kind = integer ? '整数' : '数';
    throw new UsageError(`${name} には ${range.trim()}の${kind}を指定してください：${value}`);
  }
  return number;
}

/**
 * 引数に書いたパスを絶対パスにする。相対パスは、コマンドを打った場所から解決する。
 * npm run は作業フォルダをリポジトリ直下に変えるが、打った場所を INIT_CWD に残すので、そこを起点にする。
 * 作業フォルダを起点にすると、リポジトリの下のフォルダで打った相対パスが、別のファイルを指してしまう。
 * node で直接動かしたとき（INIT_CWD がない）は、作業フォルダが打った場所なので、そこを起点にする。
 *
 * @param {string} path 引数に書いたパス（絶対パスならそのまま）
 * @param {Readonly<Record<string, string | undefined>>} [env] 環境変数（テストで差し替える）
 * @param {string} [cwd] 作業フォルダ（テストで差し替える）
 * @returns {string} 絶対パス
 * @example resolveArgumentPath('forms/a.json', { INIT_CWD: '/work' }, '/repo') // '/work/forms/a.json'
 */
export function resolveArgumentPath(path, env = process.env, cwd = process.cwd()) {
  return resolve(env.INIT_CWD ?? cwd, path);
}

/**
 * スクリプトの本体を動かし、終了コードを決める。
 * 使い方の誤り（UsageError）は、説明と使い方を出して終了コード 2 にする。それ以外の例外は受け止めずに投げ直し、
 * Node.js が場所付きで出して終了コード 1 にする（スクリプト自身の誤りを、場所から探せるようにするため）。
 *
 * @param {string} usage 使い方の誤りのときに出す使い方
 * @param {() => Promise<number | void>} main スクリプトの本体。終了コードを返す（返さなければ決めない）
 * @returns {Promise<void>}
 * @example await runCommand(USAGE, async () => (await check(parseArguments(process.argv.slice(2)))) ? 0 : 1);
 */
export async function runCommand(usage, main) {
  try {
    const exitCode = await main();
    if (exitCode !== undefined) process.exitCode = exitCode;
  } catch (error) {
    if (!(error instanceof UsageError)) throw error;
    console.error(`${error.message}\n${usage}`);
    process.exitCode = 2;
  }
}
