import type { FormatSpec, NamedFormats, ValueFormat } from '../definition/value-format.js';
import { ownValue } from './own-value.js';

/**
 * 部品の書式を、名前の参照なら帳票定義の formats から探して返す。
 *
 * @param spec 部品に書いた書式。書式そのものか、formats に置いた書式の名前
 * @param formats 帳票定義の formats（名前付きの書式）
 * @returns 書式。名前が formats にないとき（toString のように Object.prototype にだけある名前も）と、spec がないときは undefined
 * @example resolveFormat('amount', { amount: { type: 'number' } }) // { type: 'number' }
 */
export function resolveFormat(
  spec: FormatSpec | undefined,
  formats: NamedFormats = {},
): ValueFormat | undefined {
  return typeof spec === 'string' ? ownValue(formats, spec) : spec;
}
