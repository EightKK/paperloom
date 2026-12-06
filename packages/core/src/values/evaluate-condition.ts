import type { Condition } from '../definition/condition.js';
import { evaluateConditionWith } from './condition-evaluator.js';
import type { RenderScope } from './render-scope.js';
import { resolveFieldValue } from './resolve-value.js';

/**
 * 部品を表示する条件（when）を、1件分の値（scope）で判定する。
 * 形の誤り（演算が2つあるなど）は検証で知らせるので、ここでは最初に見つかった演算で判定する。
 *
 * @example evaluateCondition({ field: 'coolType', equals: 'chilled' }, scope)
 */
export function evaluateCondition(condition: Condition, scope: RenderScope): boolean {
  return evaluateConditionWith(condition, (field) => resolveFieldValue(field, scope));
}
