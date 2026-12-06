import {
  DEFAULTS,
  fixedTableHeightMm,
  fixedTableWidthMm,
  type FixedTableComponent,
} from '@paperloom/core';

/**
 * 固定行数の表の、セルと罫線の位置を計算する。表の左上を原点にした mm で返す。
 * 罫線をセルの枠線ではなく独立した線として描くのは、線の太さでセルの位置がずれないようにするため。
 *
 * 2段の明細（下段 lower のある列）では、見出しと行をそれぞれ半分の高さの上段・下段に分け、段の間の横線を
 * 下段のある列にだけ引く。下段のない列は、上下2段をつないだ1つのセルになる。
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
  /** 行ごとの上端（見出し行を除く）。 */
  readonly rowTopsMm: readonly number[];
  readonly lines: readonly GridLine[];
}

export function layoutFixedTable(
  table: FixedTableComponent,
  rowsPerPage: number,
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
  const horizontalYs = [
    0,
    ...(headerHeightMm > 0 ? [headerHeightMm] : []),
    ...rowTopsMm.slice(1),
    heightMm,
  ];
  const verticalXs = [0, ...columns.slice(1).map((column) => column.xMm), widthMm];
  const tierYs = [
    ...(headerHeightMm > 0 ? [headerHeightMm / 2] : []),
    ...rowTopsMm.map((top) => top + table.rowHeightMm / 2),
  ];
  return {
    widthMm,
    heightMm,
    headerHeightMm,
    columns,
    rowTopsMm,
    lines: linesFor(table.borders ?? DEFAULTS.tableBorders, {
      widthMm,
      heightMm,
      headerHeightMm,
      horizontalYs,
      verticalXs,
      tierLines: tierLinesOf(columns, tierYs),
    }),
  };
}

/** 列の1つの行（見出し行も）の、上段と下段の枠。下段のない列は、行の高さいっぱいの上段だけ。 */
export interface TierBoxes {
  readonly upper: CellBox;
  readonly lower: CellBox | undefined;
}

/**
 * 列の1つの行を、上段と下段に分ける。下段のある列は高さを半分ずつにする。
 *
 * @param topMm 行の上端
 * @param heightMm 行の高さ（見出し行なら見出しの高さ）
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

/**
 * 上段と下段の間の横線。下段のある列が続く範囲ごとに1本にまとめる（隣り合う列の線を継ぎ目なく引くため）。
 *
 * @param tierYs 見出しと各行の、上段と下段の境の高さ
 */
function tierLinesOf(columns: readonly ColumnBox[], tierYs: readonly number[]): GridLine[] {
  const spans: { fromXMm: number; toXMm: number }[] = [];
  columns.forEach((column, index) => {
    if (!column.hasLower) return;
    const last = spans.at(-1);
    if (last !== undefined && columns[index - 1]?.hasLower === true) {
      last.toXMm = column.xMm + column.widthMm;
    } else {
      spans.push({ fromXMm: column.xMm, toXMm: column.xMm + column.widthMm });
    }
  });
  return tierYs.flatMap((yMm) =>
    spans.map((span) => ({ fromXMm: span.fromXMm, fromYMm: yMm, toXMm: span.toXMm, toYMm: yMm })),
  );
}

interface GridGeometry {
  readonly widthMm: number;
  readonly heightMm: number;
  readonly headerHeightMm: number;
  readonly horizontalYs: readonly number[];
  readonly verticalXs: readonly number[];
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
        ...grid.verticalXs.map(vertical),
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
