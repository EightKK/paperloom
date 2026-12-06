import type { Condition } from '../definition/condition.js';
import type { Row } from '../definition/form-data.js';
import { evaluateConditionWith } from './condition-evaluator.js';
import { ownValue } from './own-value.js';

/**
 * 一覧の行についての条件（表の行の書式 rowStyles、明細の行の条件 detailWhen）を、1行の値で判定する。
 * field は行の項目名として読む。
 *
 * @example evaluateRowCondition({ field: 'status', equals: 'RUNNING' }, row)
 */
export function evaluateRowCondition(condition: Condition, row: Row): boolean {
  return evaluateConditionWith(condition, (field) => ownValue(row, field) ?? null);
}
