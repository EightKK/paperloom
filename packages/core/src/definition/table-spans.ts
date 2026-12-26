import type {
  FixedTableComponent,
  FixedTableMergedCell,
  HeaderGroup,
  TableComponent,
  TableMergedCell,
} from './components.js';
import { hasLowerCells } from './table-columns.js';

/**
 * 表の、列や段をまたぐセル（まとめの見出しと、行の書式の横の結合）。見出しのセルの組み立てはここで決め、
 * table と fixedTable の描画が同じ結果を使う。Java の draw/table/HeaderCells と同じ規則。
 */

/** 列の見出しの1つのセル。行と列は 0 から数える。 */
export interface HeaderCellSpan {
  readonly row: number;
  readonly rowSpan: number;
  readonly column: number;
  readonly columnSpan: number;
  /** 見出しの文言（$text.名前 のこともある）。 */
  readonly header: string;
  /** 見出しを書いた場所の、表からの JSON Pointer の続き（例：'/columns/0/lower'、'/headerGroups/0/1'）。 */
  readonly pointer: string;
}

/** 列の範囲（0 から数えた最初の列と、列の数）。 */
export interface ColumnSpan {
  readonly column: number;
  readonly columnSpan: number;
}

/**
 * 定義の列の範囲（1 から数え、最後の列も含む）を、0 から数えた最初の列と列の数にする。
 *
 * @example columnSpanOf({ fromColumn: 2, toColumn: 4 }) // { column: 1, columnSpan: 3 }
 */
export function columnSpanOf({
  fromColumn,
  toColumn,
}: Pick<HeaderGroup, 'fromColumn' | 'toColumn'>): ColumnSpan {
  return { column: fromColumn - 1, columnSpan: toColumn - fromColumn + 1 };
}

/** 見出しの段の数（まとめの見出しの段と、列の見出しの1段か2段）。 */
export function headerRowCountOf(table: TableComponent | FixedTableComponent): number {
  return (table.headerGroups?.length ?? 0) + (hasLowerCells(table) ? 2 : 1);
}

/**
 * 見出しのセルを、まとめの見出し（上の段から、定義に書いた順）、列の見出し（列の順。下段は上段の次）の順に返す。
 * まとめの見出しがない段は、下にあるセルを上に伸ばして埋める。下段（lower）のない列は、いちばん下の段まで伸ばす。
 *
 * @example headerCellSpansOf(table).filter(({ row }) => row === 0)
 */
export function headerCellSpansOf(table: TableComponent | FixedTableComponent): HeaderCellSpan[] {
  const groupTiers = table.headerGroups ?? [];
  const rowCount = headerRowCountOf(table);
  // 列ごとの、次のセルを置く段。
  const tops = table.columns.map(() => 0);
  const groups = groupTiers.flatMap((tier, tierIndex) =>
    tier.map((group, index): HeaderCellSpan => {
      const { column, columnSpan } = columnSpanOf(group);
      const row = tops[column] ?? 0;
      tops.fill(tierIndex + 1, column, column + columnSpan);
      const pointer = `/headerGroups/${tierIndex}/${index}`;
      return {
        row,
        rowSpan: tierIndex + 1 - row,
        column,
        columnSpan,
        header: group.header,
        pointer,
      };
    }),
  );
  const columns = table.columns.flatMap(({ header, lower }, column): HeaderCellSpan[] => {
    const row = tops[column] ?? 0;
    const pointer = `/columns/${column}`;
    const upper = { row, column, columnSpan: 1, header, pointer };
    if (lower === undefined) return [{ ...upper, rowSpan: rowCount - row }];
    const lowerCell = { row: rowCount - 1, rowSpan: 1, column, columnSpan: 1 };
    return [
      { ...upper, rowSpan: rowCount - 1 - row },
      { ...lowerCell, header: lower.header, pointer: `${pointer}/lower` },
    ];
  });
  return [...groups, ...columns];
}

/**
 * 横に結合したセルの範囲に入る列か。範囲に入る列の値・バーコード・下段は描かない。
 *
 * @example isMergedColumn(findRowStyle(table.rowStyles, row)?.mergedCells, 2)
 */
export function isMergedColumn(
  mergedCells: readonly (TableMergedCell | FixedTableMergedCell)[] | undefined,
  columnIndex: number,
): boolean {
  return (mergedCells ?? []).some(
    ({ fromColumn, toColumn }) => columnIndex >= fromColumn - 1 && columnIndex < toColumn,
  );
}
