import type { Condition } from '../definition/condition.js';
import type { Row } from '../definition/form-data.js';
import {
  addDecimals,
  DECIMAL_ZERO,
  decimalOf,
  decimalToNumber,
  type Decimal,
} from './decimal-sum.js';
import { ownValue } from './own-value.js';
import { evaluateRowCondition } from './row-condition.js';

/**
 * 一覧の行の累計（先頭から何行目の手前までの、明細の行の合計）を、一覧・項目ごとに1回だけ数えて覚えておく。
 * Java の RunningTotals と同じもの。
 *
 * 繰越（$page.carriedSum）はページごとに前のページまでのすべての行を、合計（$list.<一覧>.sum）はすべての行を足す。
 * 10進の値として正確に足す（decimal-sum.ts）のは倍精度の足し算より遅く、参照のたびに足し直すと、1万行を
 * 10行ずつのページにして毎ページ繰越を描くだけで1秒を超える。そこで paginate が1回の呼び出しに1つ作り、
 * すべてのページの scope で共有する（印字データは paginate の後で書き換えない。書き換えたら paginate し直す）。
 * 10進の足し算は順序によらず同じ値になるので、行を1つずつ足した結果と変わらない。
 */
export interface RunningTotals {
  /**
   * rows の先頭から end 行の手前までのうち、condition を満たす行（undefined ならすべての行）の field の合計。
   * 数値でない値は数えない。
   *
   * @example totals.sumBefore(lines, detailWhen, 'amount', page.firstRowIndex) // 繰越
   */
  sumBefore(
    rows: readonly Row[],
    condition: Condition | undefined,
    field: string,
    end: number,
  ): number;
}

/** 累計の表。sums[i] は先頭から i 行の手前までの合計（sums[0] は 0）。 */
interface PrefixSums {
  readonly condition: Condition | undefined;
  readonly sums: readonly Decimal[];
}

/**
 * 空の RunningTotals を作る。
 *
 * @example const totals = createRunningTotals(); totals.sumBefore(rows, undefined, 'amount', rows.length)
 */
export function createRunningTotals(): RunningTotals {
  // 一覧（同じ配列）ごとの、項目の名前と累計の表。印字データを手放せば表も消える。
  const tables = new WeakMap<readonly Row[], Map<string, PrefixSums>>();
  return {
    sumBefore(rows, condition, field, end) {
      let byField = tables.get(rows);
      if (byField === undefined) {
        byField = new Map();
        tables.set(rows, byField);
      }
      let table = byField.get(field);
      if (table === undefined || table.condition !== condition) {
        table = { condition, sums: prefixSumsOf(rows, condition, field) };
        byField.set(field, table);
      }
      const index = Math.min(Math.max(end, 0), rows.length);
      return decimalToNumber(table.sums[index] ?? DECIMAL_ZERO);
    },
  };
}

function prefixSumsOf(
  rows: readonly Row[],
  condition: Condition | undefined,
  field: string,
): Decimal[] {
  const sums = [DECIMAL_ZERO];
  let total = DECIMAL_ZERO;
  for (const row of rows) {
    const value = ownValue(row, field);
    const isCounted =
      typeof value === 'number' &&
      Number.isFinite(value) &&
      (condition === undefined || evaluateRowCondition(condition, row));
    if (isCounted) {
      total = addDecimals(total, decimalOf(value));
    }
    sums.push(total);
  }
  return sums;
}
