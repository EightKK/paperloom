import type { RowBreak, TableComponent } from '../definition/components.js';
import type { Row, ScalarValue } from '../definition/form-data.js';
import { evaluateRowCondition } from './row-condition.js';
import { resolveRowValue } from './resolve-value.js';

/**
 * 表（table）の行を、グループ（group）に分け、行ごとの改ページの決まり（rowBreaks）を付ける。
 * どのページに何行入るかは描画（ブラウザの CSS と Java の FlowTablePages）が決めるので、ここでは決めない。
 */

/** 同じページに置く指定。守れずに改ページしたときに、描画の記録に書く名前でもある。 */
export type KeepRule = 'keepWithPrevious' | 'keepWithNext';

export interface PlannedRow {
  /** 一覧の何行目か（0 から）。 */
  readonly index: number;
  /** この行の前の改ページ。page は必ずする、avoid は1ページに入る限りしない、auto は決まりがない。 */
  readonly breakBefore: 'auto' | 'page' | 'avoid';
  /** この行と前の行を同じページに置く指定。前の行の keepWithNext と、この行の keepWithPrevious。 */
  readonly keepRules: readonly KeepRule[];
}

export interface PlannedGroup {
  /** グループの見出しを描くか。by の値が空の行の集まりでは false。 */
  readonly hasHeader: boolean;
  readonly rows: readonly PlannedRow[];
}

type RuleSet = ReadonlySet<RowBreak['rule']>;

/**
 * 行をグループに分ける。group がない表では、すべての行を見出しのない1つの集まりにする。行は並べ替えず、除きもしない。
 * 同居の指定（keepWithPrevious・keepWithNext）は、集まりの中の行の間にだけ付ける。集まりの間は改ページしてよい場所と
 * して残し、グループを1ページにまとめる指定と、いつも両立するようにするため。総合計のように by が空の行は、
 * keepWithPrevious を満たし、必ず改ページする指定がなければ前のグループの続きに入れ、最後の明細と同じページに置けるようにする。
 *
 * @example planTableRows({ ...table, group: { by: 'code', header: { field: 'name' } } }, rows)
 */
export function planTableRows(
  table: Pick<TableComponent, 'group' | 'rowBreaks'>,
  rows: readonly Row[],
): PlannedGroup[] {
  const rules = rows.map((row) => rulesOf(table.rowBreaks, row));
  const groups: { key: string; hasHeader: boolean; rows: PlannedRow[] }[] = [];
  rows.forEach((row, index) => {
    const key = table.group === undefined ? '' : keyOf(resolveRowValue(row, table.group.by));
    const current = groups.at(-1);
    const isJoined =
      key === '' &&
      hasRule(rules[index], 'keepWithPrevious') &&
      !hasRule(rules[index], 'pageBreakBefore');
    if (current !== undefined && (current.key === key || isJoined)) {
      current.rows.push(plannedRow(index, rules[index], rules[index - 1]));
      return;
    }
    // 表の最初の行の前では改ページしない（列の見出しだけのページができるため）。
    const isForced =
      index > 0 && (table.group?.pageBreak === true || hasRule(rules[index], 'pageBreakBefore'));
    const first: PlannedRow = { index, breakBefore: isForced ? 'page' : 'auto', keepRules: [] };
    groups.push({ key, hasHeader: key !== '', rows: [first] });
  });
  return groups.map(({ hasHeader, rows: planned }) => ({ hasHeader, rows: planned }));
}

/** 必ず改ページする指定は、同じページに置く指定より優先する。 */
function plannedRow(
  index: number,
  rules: RuleSet | undefined,
  previous: RuleSet | undefined,
): PlannedRow {
  const keepRules: KeepRule[] = [
    ...(hasRule(previous, 'keepWithNext') ? (['keepWithNext'] as const) : []),
    ...(hasRule(rules, 'keepWithPrevious') ? (['keepWithPrevious'] as const) : []),
  ];
  const kept = keepRules.length > 0 ? 'avoid' : 'auto';
  return {
    index,
    breakBefore: hasRule(rules, 'pageBreakBefore') ? 'page' : kept,
    keepRules,
  };
}

function rulesOf(rowBreaks: readonly RowBreak[] | undefined, row: Row): RuleSet {
  const matched = (rowBreaks ?? []).filter(({ when }) => evaluateRowCondition(when, row));
  return new Set(matched.map(({ rule }) => rule));
}

function hasRule(rules: RuleSet | undefined, rule: RowBreak['rule']): boolean {
  return rules?.has(rule) === true;
}

/** 条件の equals と同じく文字として比べる（1 と "1" は同じグループ）。空は ''。 */
function keyOf(value: ScalarValue): string {
  return value === null ? '' : String(value);
}
