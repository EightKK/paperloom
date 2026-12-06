// 確認用のスクリプト（render-check・compare-renderers・form-preview）の引数を読む。
// 知らないオプション・値のないオプション・多すぎる引数は、何もせずに使い方の誤りにする。
// 書き間違えたオプション（--expect-page など）をファイルとして扱ったり捨てたりすると、
// 確かめたつもりの項目を黙って飛ばし、成功と見誤るため。
import { parseArgs } from 'node:util';

/** 使い方の誤り。スクリプトは使い方を出して、終了コード 2 で終わる。 */
export class UsageError extends Error {}

/**
 * 引数を読む。
 *
 * @param {readonly string[]} argv process.argv.slice(2)
 * @param {import('node:util').ParseArgsOptionsConfig} options 受け付けるオプション（node:util の parseArgs と同じ形）
 * @param {number} maxPositionals オプションでない引数の数の上限
 * @returns {{ values: Record<string, string | boolean | string[] | undefined>, positionals: string[] }} 読んだ値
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
