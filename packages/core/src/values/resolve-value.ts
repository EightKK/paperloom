import type { Condition } from '../definition/condition.js';
import type { Row, ScalarValue } from '../definition/form-data.js';
import { sumDecimals } from './decimal-sum.js';
import { parseFieldReference, type FieldReference } from './field-reference.js';
import type { PageScope, RenderScope } from './render-scope.js';
import { ownValue } from './own-value.js';
import { evaluateRowCondition } from './row-condition.js';
import { createRunningTotals, type RunningTotals } from './running-totals.js';

/** detailSumBefore の end に渡すと、一覧のすべての行を足す。 */
const ALL_ROWS = Number.POSITIVE_INFINITY;

/**
 * 参照（field）の値を取り出す。値がない・その帳票で使えない参照のときは null を返す。
 * 参照の誤りは帳票定義の検証で見つける前提なので、ここでは例外を投げない。
 *
 * @example resolveFieldValue('$page.sum.amount', scope) // このページの amount の合計
 */
export function resolveFieldValue(reference: string, scope: RenderScope): ScalarValue {
  const parsed = parseFieldReference(reference);
  if (parsed === undefined) {
    return null;
  }
  switch (parsed.kind) {
    case 'value':
      return ownValue(scope.values, parsed.key) ?? null;
    case 'pageNumber':
    case 'pageCount':
    case 'pageIsLast':
    case 'pageSum':
    case 'pageCarriedSum':
      return scope.page === undefined ? null : resolvePageValue(parsed, scope.page, scope);
    case 'listCount':
      return detailRowsOf(ownValue(scope.lists, parsed.list) ?? [], parsed.list, scope).length;
    case 'listSum':
      return detailSumBefore(parsed.list, parsed.field, ALL_ROWS, scope);
    case 'recordNumber':
      return scope.record.number;
    case 'recordCount':
      return scope.record.count;
    case 'text':
      return ownValue(scope.texts, parsed.name) ?? null;
    case 'copyLabel':
      return scope.copy?.label ?? null;
    case 'copyId':
      return scope.copy?.id ?? null;
    case 'copyNumber':
      return scope.copy?.number ?? null;
    case 'copyCount':
      return scope.copy?.count ?? null;
  }
}

type PageReference = Extract<
  FieldReference,
  { kind: 'pageNumber' | 'pageCount' | 'pageIsLast' | 'pageSum' | 'pageCarriedSum' }
>;

/** $page で始まる参照の値。ページを分ける帳票（page がある scope）でだけ呼ぶ。 */
function resolvePageValue(
  reference: PageReference,
  page: PageScope,
  scope: RenderScope,
): ScalarValue {
  switch (reference.kind) {
    case 'pageNumber':
      return page.number;
    case 'pageCount':
      return page.count;
    case 'pageIsLast':
      return page.number === page.count;
    case 'pageSum':
      return sumOf(detailRowsOf(page.rows, page.list, scope), reference.field);
    case 'pageCarriedSum':
      return page.list === undefined
        ? 0
        : detailSumBefore(page.list, reference.field, page.firstRowIndex, scope);
  }
}

/** 一覧の行から、項目の値を取り出す。 */
export function resolveRowValue(row: Row, field: string): ScalarValue {
  return ownValue(row, field) ?? null;
}

/**
 * 合計と件数に数える行。一覧に明細の行の条件（detailWhen）があれば、満たす行だけにする。
 * 変換の側で一覧に入れた小計・見出しの行を、頁計・繰越・合計に二重に数えないため。
 */
function detailRowsOf(
  rows: readonly Row[],
  list: string | undefined,
  scope: RenderScope,
): readonly Row[] {
  const condition = list === undefined ? undefined : detailConditionOf(list, scope);
  return condition === undefined
    ? rows
    : rows.filter((row) => evaluateRowCondition(condition, row));
}

function detailConditionOf(list: string, scope: RenderScope): Condition | undefined {
  return ownValue(scope.detailWhen ?? {}, list);
}

/**
 * 一覧の先頭から end 行の手前までの、明細の行の合計（ALL_ROWS なら一覧の合計、ページの最初の行なら繰越）。
 * 繰越はページごとに前のすべての行を足すので、paginate が scope に置いた累計（runningTotals）を使う。
 */
function detailSumBefore(list: string, field: string, end: number, scope: RenderScope): number {
  const rows = ownValue(scope.lists, list) ?? [];
  return totalsOf(scope).sumBefore(rows, detailConditionOf(list, scope), field, end);
}

/** scope の累計。paginate を通さずに作った scope には累計がないので、その場で数える（結果は同じ）。 */
function totalsOf(scope: RenderScope): RunningTotals {
  return scope.runningTotals ?? createRunningTotals();
}

/**
 * 数値の項目を合計する。数値でない値は数えない。
 * 倍精度のまま足すと、0.7 + 0.105 が 0.8049999999999999 になり、小数2桁の書式で 0.81 でなく 0.80 と表示される
 * （書式で桁数を決めても、丸める前の値がすでにずれているので直らない）。そこで、各行の値を書いたとおりの10進の値
 * として正確に足し、和を1回だけ丸める（sumDecimals）。
 *
 * @example sumOf([{ amount: 0.7 }, { amount: 0.105 }], 'amount') // 0.805
 */
export function sumOf(rows: readonly Row[], field: string): number {
  return sumDecimals(numbersOf(rows, field));
}

function* numbersOf(rows: readonly Row[], field: string): Generator<number> {
  for (const row of rows) {
    const value = ownValue(row, field);
    if (typeof value === 'number' && Number.isFinite(value)) {
      yield value;
    }
  }
}
