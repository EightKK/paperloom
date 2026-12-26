import {
  DEFAULTS,
  fixedTableHeightMm,
  fixedTableWidthMm,
  headerCellSpansOf,
  headerRowCountOf,
  isMergedColumn,
  type ColumnSpan,
  type FixedTableComponent,
  type FixedTableRowStyle,
  type HeaderCellSpan,
} from '@paperloom/core';

/**
 * 固定行数の表の、セルと罫線の位置を計算する。表の左上を原点にした mm で返す。
 * 罫線をセルの枠線ではなく独立した線として描くのは、線の太さでセルの位置がずれないようにするため。
 *
 * 2段の明細（下段 lower のある列）では、行を半分の高さの上段・下段に分け、段の間の横線を下段のある列にだけ引く。
 * 下段のない列は、上下2段をつないだ1つのセルになる。見出しは、まとめの見出し（headerGroups）も含めた段の数で、
 * 高さを等しく分ける。横に結合したセル（行の書式の mergedCells）の中には、列の間の縦線を引かない。
 */

export interface CellBox {
  readonly xMm: number;
  readonly yMm: number;
  readonly widthMm: number;
  readonly heightMm: number;
}

export interface GridLine {
  readonly fromXMm: number;
  readonly fromYMm: number;
  readonly toXMm: number;
  readonly toYMm: number;
}

/** 列の左端と幅と、下段（lower）があるか。 */
export interface ColumnBox {
  readonly xMm: number;
  readonly widthMm: number;
  readonly hasLower: boolean;
}

export interface FixedTableLayout {
  readonly widthMm: number;
  readonly heightMm: number;
  readonly headerHeightMm: number;
  /** 列ごとの左端と幅。 */
  readonly columns: readonly ColumnBox[];
  /** 見出しのセル。見出しを出さない表では空。 */
  readonly headerCells: readonly HeaderCellBox[];
  /** 行ごとの上端（見出し行を除く）。 */
  readonly rowTopsMm: readonly number[];
  readonly lines: readonly GridLine[];
}

/**
 * @param mergedRows データのある行ごとの、横に結合したセル（結合のない行は undefined）
 */
export function layoutFixedTable(
  table: FixedTableComponent,
  rowsPerPage: number,
  mergedRows: readonly MergedCells[] = [],
): FixedTableLayout {
  const headerHeightMm = table.headerHeightMm ?? DEFAULTS.fixedTableHeaderHeightMm;
  const columns = columnBoxes(table);
  // 表の大きさは、配置の検証（core）と同じ計算にする。
  const widthMm = fixedTableWidthMm(table);
  const heightMm = fixedTableHeightMm(table, rowsPerPage);
  const rowTopsMm = Array.from(
    { length: rowsPerPage },
    (_, index) => headerHeightMm + index * table.rowHeightMm,
  );
  const headerCells = headerHeightMm > 0 ? headerBoxesOf(table, columns, headerHeightMm) : [];
  const horizontalYs = horizontalYsOf(headerHeightMm, rowTopsMm, heightMm);
  const tierLines = [
    ...headerTierLinesOf(headerCells, headerHeightMm),
    ...rowTopsMm.flatMap((top, index) =>
      tierLinesOf(columns, top + table.rowHeightMm / 2, mergedRows[index]),
    ),
  ];
  const innerVerticalLines = columns.slice(1).flatMap(({ xMm }, index) => {
    const gaps = verticalGapsOf(headerCells, rowTopsMm, table.rowHeightMm, mergedRows, index + 1);
    return verticalLinesOf(xMm, heightMm, gaps);
  });
  const size = { widthMm, heightMm, headerHeightMm };
  const inner = { horizontalYs, tierLines, innerVerticalLines };
  const lines = linesFor(table.borders ?? DEFAULTS.tableBorders, { ...size, ...inner });
  return { ...size, columns, headerCells, rowTopsMm, lines };
}

/** 表の幅いっぱいの横線の位置。上端、見出しの下、行の間、下端。 */
function horizontalYsOf(
  headerHeightMm: number,
  rowTopsMm: readonly number[],
  heightMm: number,
): number[] {
  return [0, ...(headerHeightMm > 0 ? [headerHeightMm] : []), ...rowTopsMm.slice(1), heightMm];
}

type MergedCells = FixedTableRowStyle['mergedCells'];

/** 見出しのセルの枠と、描く内容。 */
export interface HeaderCellBox extends CellBox {
  readonly span: HeaderCellSpan;
}

/** 見出しのセルの枠。見出しの高さを、段の数で等しく分ける。 */
function headerBoxesOf(
  table: FixedTableComponent,
  columns: readonly ColumnBox[],
  headerHeightMm: number,
): HeaderCellBox[] {
  const rowCount = headerRowCountOf(table);
  const yOf = (row: number): number => (headerHeightMm * row) / rowCount;
  return headerCellSpansOf(table).map((span) => {
    const yMm = yOf(span.row);
    const heightMm = yOf(span.row + span.rowSpan) - yMm;
    return { span, ...columnRangeBoxOf(columns, span), yMm, heightMm };
  });
}

/** 続いた列の、左端と幅の合計。 */
export function columnRangeBoxOf(
  columns: readonly ColumnBox[],
  { column, columnSpan }: ColumnSpan,
): Pick<CellBox, 'xMm' | 'widthMm'> {
  const range = columns.slice(column, column + columnSpan);
  return {
    xMm: range[0]?.xMm ?? 0,
    widthMm: range.reduce((total, { widthMm }) => total + widthMm, 0),
  };
}

/** 見出しのセルが、列の境（boundary 番目の列の左端）をまたぐか。 */
function isAcross({ span }: HeaderCellBox, boundary: number): boolean {
  return span.column < boundary && boundary < span.column + span.columnSpan;
}

function isColumnBoundaryMerged(mergedCells: MergedCells, boundary: number): boolean {
  return (mergedCells ?? []).some(
    ({ fromColumn, toColumn }) => fromColumn - 1 < boundary && boundary < toColumn,
  );
}

/** 列の境（boundary 番目の列の左端）を、まとめの見出しと横に結合したセルがまたぐ範囲。 */
function verticalGapsOf(
  headerCells: readonly HeaderCellBox[],
  rowTopsMm: readonly number[],
  rowHeightMm: number,
  mergedRows: readonly MergedCells[],
  boundary: number,
): VerticalGap[] {
  return [
    ...headerCells.filter((cell) => isAcross(cell, boundary)),
    ...rowTopsMm
      .filter((_, row) => isColumnBoundaryMerged(mergedRows[row], boundary))
      .map((yMm) => ({ yMm, heightMm: rowHeightMm })),
  ];
}

type VerticalGap = Pick<CellBox, 'yMm' | 'heightMm'>;

/** 列の間の縦線。結合したセルの中（gaps）には引かない。 */
function verticalLinesOf(xMm: number, heightMm: number, gaps: readonly VerticalGap[]): GridLine[] {
  const lines: GridLine[] = [];
  const add = (fromYMm: number, toYMm: number): void => {
    if (toYMm > fromYMm) lines.push({ fromXMm: xMm, fromYMm, toXMm: xMm, toYMm });
  };
  let fromYMm = 0;
  for (const gap of [...gaps].sort((a, b) => a.yMm - b.yMm)) {
    add(fromYMm, gap.yMm);
    fromYMm = gap.yMm + gap.heightMm;
  }
  add(fromYMm, heightMm);
  return lines;
}

/** 見出しの段の間の横線。見出しのいちばん下まで届くセルの下は、見出しと行の間の線として引く。 */
function headerTierLinesOf(cells: readonly HeaderCellBox[], headerHeightMm: number): GridLine[] {
  const bottomOf = ({ yMm, heightMm }: CellBox): number => yMm + heightMm;
  const rows = Math.max(0, ...cells.map(({ span }) => span.row + span.rowSpan));
  return Array.from({ length: Math.max(rows - 1, 0) }, (_, index) => index + 1).flatMap((row) => {
    const above = cells.filter(({ span }) => span.row + span.rowSpan === row);
    const [first] = above;
    return first === undefined || bottomOf(first) >= headerHeightMm
      ? []
      : joinedLinesOf(above, bottomOf(first));
  });
}

/** 左右に続くセルの下の横線を、1本にまとめる（隣り合う列の線を継ぎ目なく引くため）。 */
function joinedLinesOf(
  cells: readonly Pick<CellBox, 'xMm' | 'widthMm'>[],
  yMm: number,
): GridLine[] {
  const spans: { fromXMm: number; toXMm: number }[] = [];
  for (const { xMm, widthMm } of [...cells].sort((a, b) => a.xMm - b.xMm)) {
    const last = spans.at(-1);
    if (last !== undefined && Math.abs(last.toXMm - xMm) < SAME_POSITION_MM) {
      last.toXMm = xMm + widthMm;
    } else {
      spans.push({ fromXMm: xMm, toXMm: xMm + widthMm });
    }
  }
  return spans.map(({ fromXMm, toXMm }) => ({ fromXMm, fromYMm: yMm, toXMm, toYMm: yMm }));
}

/** 幅を足し合わせた位置の、計算の誤差として同じとみなす差。 */
const SAME_POSITION_MM = 1e-6;

/** 列の1つの行の、上段と下段の枠。下段のない列は、行の高さいっぱいの上段だけ。 */
export interface TierBoxes {
  readonly upper: CellBox;
  readonly lower: CellBox | undefined;
}

/**
 * 列の1つの行を、上段と下段に分ける。下段のある列は高さを半分ずつにする。
 *
 * @param topMm 行の上端
 * @param heightMm 行の高さ
 */
export function tierBoxesOf(column: ColumnBox, topMm: number, heightMm: number): TierBoxes {
  const upperHeightMm = column.hasLower ? heightMm / 2 : heightMm;
  const box = (yMm: number, height: number): CellBox => ({
    xMm: column.xMm,
    yMm,
    widthMm: column.widthMm,
    heightMm: height,
  });
  return {
    upper: box(topMm, upperHeightMm),
    lower: column.hasLower ? box(topMm + upperHeightMm, heightMm - upperHeightMm) : undefined,
  };
}

function columnBoxes(table: FixedTableComponent): ColumnBox[] {
  let xMm = 0;
  return table.columns.map((column) => {
    const box = { xMm, widthMm: column.widthMm, hasLower: column.lower !== undefined };
    xMm += column.widthMm;
    return box;
  });
}

/** 1つの行の、上段と下段の間の横線。下段のある列にだけ引く。結合したセルの範囲に入る列には引かない。 */
function tierLinesOf(
  columns: readonly ColumnBox[],
  yMm: number,
  mergedCells: MergedCells,
): GridLine[] {
  return joinedLinesOf(
    columns.filter(({ hasLower }, index) => hasLower && !isMergedColumn(mergedCells, index)),
    yMm,
  );
}

interface GridGeometry {
  readonly widthMm: number;
  readonly heightMm: number;
  readonly headerHeightMm: number;
  readonly horizontalYs: readonly number[];
  readonly innerVerticalLines: readonly GridLine[];
  readonly tierLines: readonly GridLine[];
}

/** 罫線の引き方ごとの線。段の間の横線は、横線を引く all と horizontal にだけ引く。 */
function linesFor(
  borders: NonNullable<FixedTableComponent['borders']>,
  grid: GridGeometry,
): GridLine[] {
  const horizontal = (yMm: number): GridLine => ({
    fromXMm: 0,
    fromYMm: yMm,
    toXMm: grid.widthMm,
    toYMm: yMm,
  });
  const vertical = (xMm: number): GridLine => ({
    fromXMm: xMm,
    fromYMm: 0,
    toXMm: xMm,
    toYMm: grid.heightMm,
  });
  switch (borders) {
    case 'all':
      return [
        ...grid.horizontalYs.map(horizontal),
        ...grid.tierLines,
        vertical(0),
        ...grid.innerVerticalLines,
        vertical(grid.widthMm),
      ];
    case 'horizontal':
      return [...grid.horizontalYs.map(horizontal), ...grid.tierLines];
    case 'outer':
      return [
        horizontal(0),
        ...(grid.headerHeightMm > 0 ? [horizontal(grid.headerHeightMm)] : []),
        horizontal(grid.heightMm),
        vertical(0),
        vertical(grid.widthMm),
      ];
    case 'none':
      return [];
  }
}
