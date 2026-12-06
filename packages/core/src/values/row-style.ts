import type { RowStyle } from '../definition/components.js';
import type { Row } from '../definition/form-data.js';
import { evaluateRowCondition } from './row-condition.js';

/**
 * 表の行に使う書式を選ぶ。rowStyles を上から順に確かめ、最初に条件を満たしたものを返す。
 * 複数の書式を重ねないのは、どの行がどの見た目になるかを定義の上から1つずつ読んで分かるようにするため。
 *
 * @returns 使う書式。どれも満たさない・rowStyles がないときは undefined
 * @example findRowStyle(table.rowStyles, row)?.fill
 */
export function findRowStyle(
  rowStyles: readonly RowStyle[] | undefined,
  row: Row,
): RowStyle | undefined {
  return rowStyles?.find((style) => evaluateRowCondition(style.when, row));
}
