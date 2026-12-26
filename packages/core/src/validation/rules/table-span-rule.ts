import type { HeaderGroup } from '../../definition/components.js';
import { createError, type Issue } from '../issue.js';
import type { DefinitionRule } from './definition-rule.js';

/**
 * 表の列の範囲（まとめの見出し headerGroups と、行の書式の横の結合 mergedCells）を確かめる。
 * - 範囲が表の列の中にあり、最初の列が最後の列より後ろでないこと（結合は2列以上）
 * - 同じ段の見出しどうし・同じ行の書式の結合どうしの範囲が重ならないこと
 * - 下の段の見出しが、上の段の見出しの境をまたがないこと（またぐと、見出しのセルを四角に組み立てられない）
 */
export const tableSpanRule: DefinitionRule = (_definition, visits) =>
  visits.flatMap(({ component, path }) => {
    if (component.type !== 'table' && component.type !== 'fixedTable') return [];
    const columnCount = component.columns.length;
    const headerRanges = (component.headerGroups ?? []).map((tier, tierIndex) =>
      tier.map((group, index) => rangeOf(group, `${path}/headerGroups/${tierIndex}/${index}`)),
    );
    const mergedRanges = (component.rowStyles ?? []).map(({ mergedCells }, styleIndex) =>
      (mergedCells ?? []).map((cell, index) =>
        rangeOf(cell, `${path}/rowStyles/${styleIndex}/mergedCells/${index}`),
      ),
    );
    return [
      ...headerRanges.flatMap((ranges) => checkRanges(ranges, columnCount, 1)),
      ...checkNesting(headerRanges, columnCount),
      ...mergedRanges.flatMap((ranges) => checkRanges(ranges, columnCount, 2)),
    ];
  });

/** 列の範囲（1 から数え、最後の列も含む）と、それを書いた場所。 */
interface ColumnRange {
  readonly from: number;
  readonly to: number;
  readonly path: string;
}

function rangeOf(
  { fromColumn, toColumn }: Pick<HeaderGroup, 'fromColumn' | 'toColumn'>,
  path: string,
): ColumnRange {
  return { from: fromColumn, to: toColumn, path };
}

const isValid = ({ from, to }: ColumnRange, columnCount: number, minColumns: number): boolean =>
  to - from + 1 >= minColumns && to <= columnCount;

const overlaps = (a: ColumnRange, b: ColumnRange): boolean => a.from <= b.to && b.from <= a.to;

const textOf = ({ from, to }: ColumnRange): string => `${from}〜${to} 列目`;

/** 1つの段（1つの行の書式）の範囲が、列の中にあり、互いに重ならないか。範囲の誤ったものは、重なりを確かめない。 */
function checkRanges(
  ranges: readonly ColumnRange[],
  columnCount: number,
  minColumns: number,
): Issue[] {
  return ranges.flatMap((range, index) => {
    if (!isValid(range, columnCount, minColumns)) {
      return [invalidRange(range, columnCount, minColumns)];
    }
    const other = ranges
      .slice(0, index)
      .find((earlier) => isValid(earlier, columnCount, minColumns) && overlaps(earlier, range));
    return other === undefined
      ? []
      : [overlap(range, `${textOf(range)}が、${textOf(other)}の指定と重なっています`)];
  });
}

/** 下の段の見出しが、上の段の見出しの範囲に収まるか、上の段の見出しのない列だけにあるか。 */
function checkNesting(tiers: readonly ColumnRange[][], columnCount: number): Issue[] {
  const valid = tiers.map((tier) => tier.filter((range) => isValid(range, columnCount, 1)));
  return valid.slice(1).flatMap((tier, index) =>
    tier.flatMap((range) => {
      const crossed = (valid[index] ?? []).find(
        (upper) => overlaps(upper, range) && !(upper.from <= range.from && range.to <= upper.to),
      );
      return crossed === undefined
        ? []
        : [
            overlap(
              range,
              `${textOf(range)}の見出しが、上の段の ${textOf(crossed)}の見出しの境をまたいでいます。上の段の見出しの範囲に収めてください`,
            ),
          ];
    }),
  );
}

function invalidRange(range: ColumnRange, columnCount: number, minColumns: number): Issue {
  const rule =
    minColumns === 1
      ? 'fromColumn は toColumn 以下に'
      : '結合する範囲は2列以上（fromColumn は toColumn より前）に';
  return createError(
    'layout.invalid_column_range',
    range.path,
    `列の範囲 ${range.from}〜${range.to} が正しくありません。${rule}、toColumn は列の数（${columnCount}）以下にしてください`,
  );
}

function overlap(range: ColumnRange, message: string): Issue {
  return createError('layout.column_range_overlap', range.path, message);
}
