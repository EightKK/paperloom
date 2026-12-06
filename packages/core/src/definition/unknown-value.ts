/**
 * 型の決まっていない値（JSON を読み込んだだけの値、catch で受け取った例外）を調べる関数。
 * 帳票定義・コマンド・バーコードのどこからでも使えるよう、ほかのモジュールに依存しない。
 */

/**
 * JSON を読み込んだだけの値が、オブジェクト（null と配列を除く）か。形の検証の前に、項目を引けるかを決めるために使う。
 *
 * @example isJsonObject({ values: {} }) // true
 * @example isJsonObject([{ values: {} }]) // false
 */
export function isJsonObject(value: unknown): value is Readonly<Record<string, unknown>> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/**
 * 受け取った例外を、知らせる文に添える理由にする。Error ならその message、それ以外は文字にしたもの。
 *
 * @example errorReasonOf(new Error('ENOENT: no such file')) // 'ENOENT: no such file'
 */
export function errorReasonOf(error: unknown): string {
  return error instanceof Error ? error.message : String(error);
}
