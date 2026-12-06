import type { Condition } from '../definition/condition.js';
import type { ScalarValue } from '../definition/form-data.js';

/**
 * 条件（when・rowStyles・detailWhen）を判定する。field の値の取り出し方（帳票の値か、一覧の行か）だけを
 * 呼び出し側が渡す。形の誤り（演算が2つあるなど）は検証で知らせるので、ここでは最初に見つかった演算で判定する。
 */
export function evaluateConditionWith(
  condition: Condition,
  resolve: (field: string) => ScalarValue,
): boolean {
  if (condition.all !== undefined) {
    return condition.all.every((child) => evaluateConditionWith(child, resolve));
  }
  if (condition.any !== undefined) {
    return condition.any.some((child) => evaluateConditionWith(child, resolve));
  }
  if (condition.not !== undefined) {
    return !evaluateConditionWith(condition.not, resolve);
  }
  const value = condition.field === undefined ? null : resolve(condition.field);
  return compare(value ?? null, condition);
}

function compare(value: ScalarValue, condition: Condition): boolean {
  if (condition.isEmpty !== undefined) return isEmpty(value) === condition.isEmpty;
  if (condition.equals !== undefined) return isSame(value, condition.equals);
  if (condition.notEquals !== undefined) return !isSame(value, condition.notEquals);
  if (condition.in !== undefined) return condition.in.some((item) => isSame(value, item));
  if (condition.notIn !== undefined) return !condition.notIn.some((item) => isSame(value, item));
  if (condition.greaterThan !== undefined) return order(value, condition.greaterThan) > 0;
  if (condition.greaterOrEqual !== undefined) return order(value, condition.greaterOrEqual) >= 0;
  if (condition.lessThan !== undefined) return order(value, condition.lessThan) < 0;
  if (condition.lessOrEqual !== undefined) return order(value, condition.lessOrEqual) <= 0;
  return true;
}

function isEmpty(value: ScalarValue): boolean {
  return value === null || value === '';
}

/** 等しいか。書式の map と同じく文字として比べる（1 と "1" は等しい）。null は空と等しい。 */
function isSame(value: ScalarValue, expected: ScalarValue): boolean {
  if (expected === null) return isEmpty(value);
  return !isEmpty(value) && String(value) === String(expected);
}

/**
 * 大小の比較。両方が数なら数として、それ以外は文字として比べる（YYYY-MM-DD の日付も正しく並ぶ）。
 * 値が空なら比べられないので、どの比較も成り立たないようにする（NaN を返す）。
 */
function order(value: ScalarValue, expected: number | string): number {
  if (isEmpty(value) || typeof value === 'boolean') return Number.NaN;
  if (typeof value === 'number' && typeof expected === 'number') return value - expected;
  const [left, right] = [String(value), String(expected)];
  return left === right ? 0 : left > right ? 1 : -1;
}
