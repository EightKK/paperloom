import {
  DEFAULTS,
  columnSpanOf,
  findRowStyle,
  headerCellSpansOf,
  headerRowCountOf,
  isMergedColumn,
  isTwoDimensional,
  planTableRows,
  resolveLabel,
  rowStyleIndexOf,
  type BarcodeComponent,
  type HeaderCellSpan,
  type ImageComponent,
  type NamedFormats,
  type PlannedRow,
  type Row,
  type TableColumn,
  type TableComponent,
  type TableRowStyle,
} from '@paperloom/core';
import type { CSSProperties } from 'vue';
import { cellBarcodeValueOf, cellImagePathOf, cellTextOf } from '../values/component-text.js';
import { columnBarcodeOf } from './column-barcode.js';
import { columnImageOf } from './column-image.js';
import { mm } from './css-units.js';
import { cellKeyOf, headerCellKeyOf, mergedCellKeyOf } from './table-cell-keys.js';
import { horizontalAlignStyle } from './text-style.js';

/**
 * 流し込み型の表（table）の見出しと行を、HTML の表の行（tr）とセル（th・td）の形にする。
 *
 * 2段の明細（下段 lower のある列がある表）では、見出しと1件の行をそれぞれ上段と下段の2つの tr にする。
 * 下段のない列は rowspan="2" で上下2段をつなぐ。上段の tr には改ページしない印（pl-table__upper）を付け、
 * 1件の上段と下段が別のページに分かれないようにする（rowspan のセルがない表でも分かれないように）。
 *
 * まとめの見出し（headerGroups）と、横に結合したセル（行の書式の mergedCells）は colspan でつなぐ。
 */

type CellStyle = Readonly<CSSProperties>;

/** 見出しのセル。 */
export interface HeaderCell {
  readonly key: string;
  readonly text: string;
  readonly rowspan: number | undefined;
  readonly colspan: number | undefined;
  /** 見出しのいちばん下の段まで届くセル（この下に、見出しと行の間の罫線を引く）。 */
  readonly isBottom: boolean;
  readonly style: CellStyle;
}

/** 行のセル。barcode・image の列は文字の代わりにバーコード・画像を描く（値が空なら何も描かない）。 */
export interface BodyCell {
  readonly key: string;
  readonly columnIndex: number;
  readonly text: string;
  readonly barcode: BarcodeComponent | undefined;
  readonly image: ImageComponent | undefined;
  /** 1次元バーコードのセル。読み取りに要る左右の余白（クワイエットゾーン）を広げる。 */
  readonly linear: boolean;
  readonly rowspan: number | undefined;
  /** 横に結合したセルの列の数。 */
  readonly colspan: number | undefined;
  readonly style: CellStyle;
}

/** 1件の行のうちの1つの tr。2段の明細では上段と下段の2つ、そうでなければ1つ。 */
export interface BodyTier {
  readonly cells: readonly BodyCell[];
  /** 2段の明細の上段（この tr の後では改ページしない）。 */
  readonly isUpper: boolean;
  /** この tr の最低の高さ。 */
  readonly style: CellStyle;
}

/** 1件の行。偶数件目（2件目・4件目…）は偶数行の背景（stripeFill）を敷く。 */
export interface BodyRecord {
  /** 一覧の何行目か（0 から）。 */
  readonly index: number;
  /** この行の前の改ページの決まり。 */
  readonly breakBefore: PlannedRow['breakBefore'];
  readonly tiers: readonly BodyTier[];
  readonly isStriped: boolean;
}

/** 行の集まり。group のない表では、すべての行で1つ。 */
export interface BodyGroup {
  readonly firstRowIndex: number;
  readonly breakBefore: PlannedRow['breakBefore'];
  /** 1ページに入る限り、途中で改ページしないか。by の値が空の行の集まりはグループではないので、当てはめない。 */
  readonly isKeptTogether: boolean;
  /** グループの見出し。見出しを付けない集まりでは undefined。 */
  readonly header: { readonly text: string; readonly style: CellStyle } | undefined;
  readonly records: readonly BodyRecord[];
}

/** 2段の明細の段の数（上下2段をつなぐセルの rowspan）。 */
const TWO_TIERS = 2;

/** 見出しの tr ごとのセル。まとめの見出しの段の下に、列の見出しの1段か、2段の明細の上段・下段を並べる。 */
export function headerTiersOf(
  table: TableComponent,
  texts: Readonly<Record<string, string>>,
): HeaderCell[][] {
  const rowCount = headerRowCountOf(table);
  const cells = headerCellSpansOf(table);
  return Array.from({ length: rowCount }, (_, row) =>
    cells
      .filter((cell) => cell.row === row)
      .sort((a, b) => a.column - b.column)
      .map((cell) => ({
        key: headerCellKeyOf(cell),
        text: resolveLabel(cell.header, texts),
        rowspan: spanOf(cell.rowSpan),
        colspan: spanOf(cell.columnSpan),
        isBottom: row + cell.rowSpan === rowCount,
        style: horizontalAlignStyle(headerAlignOf(table, cell)),
      })),
  );
}

/** まとめの見出しは範囲の中央に置く。列の見出しは headerAlign に、なければ列（下段は lower）の揃えに合わせる。 */
function headerAlignOf(
  { columns, headerAlign }: TableComponent,
  { pointer, column }: HeaderCellSpan,
): NonNullable<TableColumn['align']> {
  if (pointer.startsWith('/headerGroups/')) return 'center';
  if (headerAlign !== undefined) return headerAlign;
  const cell = columns[column];
  return (pointer.endsWith('/lower') ? cell?.lower : cell)?.align ?? DEFAULTS.horizontalAlign;
}

/** rowspan・colspan の属性の値。1 なら属性を付けない。 */
function spanOf(count: number): number | undefined {
  return count === 1 ? undefined : count;
}

/** 行を、グループごとにまとめる。group のない表では、1つの集まりにする。 */
export function bodyGroupsOf(
  table: TableComponent,
  rows: readonly Row[],
  formats: NamedFormats,
): BodyGroup[] {
  const toRecord = recordMaker(table, formats);
  return planTableRows(table, rows).map(({ hasHeader, rows: planned }) => {
    const [first] = planned;
    const firstRowIndex = first?.index ?? 0;
    return {
      firstRowIndex,
      breakBefore: first?.breakBefore ?? 'auto',
      isKeptTogether: hasHeader && table.group?.keepTogether === true,
      header: hasHeader ? groupHeaderOf(table, rows[firstRowIndex] ?? {}, formats) : undefined,
      records: planned.map(({ index, breakBefore }, position) => ({
        ...toRecord(rows[index] ?? {}, index),
        // 集まりの最初の行の前の改ページは、集まり（グループの見出し）の前でする。
        breakBefore: position === 0 && table.group !== undefined ? 'auto' : breakBefore,
      })),
    };
  });
}

function groupHeaderOf(
  { group }: TableComponent,
  row: Row,
  formats: NamedFormats,
): BodyGroup['header'] {
  if (group === undefined) return undefined;
  const { header } = group;
  return {
    text: cellTextOf(header, row, formats),
    style: {
      color: header.color,
      backgroundColor: header.fill,
      fontWeight: (header.bold ?? DEFAULTS.tableGroupHeaderBold) ? 700 : undefined,
    },
  };
}

/** 行（1件）の tr とセル。行の書式（rowStyles）は列の色と偶数行の背景より優先する。 */
function recordMaker(
  table: TableComponent,
  formats: NamedFormats,
): (row: Row, rowIndex: number) => Omit<BodyRecord, 'breakBefore'> {
  return (row, rowIndex) => {
    const rowStyle = findRowStyle(table.rowStyles, row);
    const target: RowTarget = { table, formats, row, rowIndex, rowStyle };
    const upper = upperCellsOf(target);
    const lower = lowerCellsOf(target);
    const minHeightMm = rowStyle?.minHeightMm ?? table.minRowHeightMm;
    const heightOf = (tierCount: number): CellStyle =>
      minHeightMm === undefined ? {} : { height: mm(minHeightMm / tierCount) };
    // 下段の列がすべて結合したセルに入る行は、2段の明細の表でも1つの tr にする（空の tr を作らない）。
    const tiers: BodyTier[] =
      lower.length > 0
        ? [
            { cells: upper, isUpper: true, style: heightOf(TWO_TIERS) },
            { cells: lower, isUpper: false, style: heightOf(TWO_TIERS) },
          ]
        : [{ cells: upper, isUpper: false, style: heightOf(1) }];
    return { index: rowIndex, tiers, isStriped: rowIndex % 2 === 1 };
  };
}

/** セルを作る行。 */
interface RowTarget {
  readonly table: TableComponent;
  readonly formats: NamedFormats;
  readonly row: Row;
  readonly rowIndex: number;
  readonly rowStyle: TableRowStyle | undefined;
}

function cellStyleOf(
  { rowStyle }: RowTarget,
  column: TableColumn | undefined,
  align: TableColumn['align'],
): CellStyle {
  return {
    ...horizontalAlignStyle(align ?? DEFAULTS.horizontalAlign),
    color: rowStyle?.color ?? column?.color,
    backgroundColor: rowStyle?.fill ?? column?.backgroundColor,
    fontWeight: rowStyle?.bold === true ? 700 : undefined,
  };
}

/** 上段の tr のセル。下段のない列と、横に結合したセルは、2段の明細では上下2段をつなぐ。 */
function upperCellsOf(target: RowTarget): BodyCell[] {
  const { table, formats, row, rowIndex, rowStyle } = target;
  const mergedCells = rowStyle?.mergedCells;
  const isTwoTier = table.columns.some(
    ({ lower }, index) => lower !== undefined && !isMergedColumn(mergedCells, index),
  );
  const spanning = isTwoTier ? TWO_TIERS : undefined;
  const columns = table.columns.flatMap((column, columnIndex): BodyCell[] =>
    isMergedColumn(mergedCells, columnIndex)
      ? []
      : [
          {
            ...upperCellOf(column, row, formats),
            key: cellKeyOf(`cell-${rowIndex}`, columnIndex, false),
            columnIndex,
            rowspan: column.lower === undefined ? spanning : undefined,
            colspan: undefined,
            style: cellStyleOf(target, column, column.align),
          },
        ],
  );
  const merged = (mergedCells ?? []).map((cell, index): BodyCell => {
    const { column, columnSpan } = columnSpanOf(cell);
    return {
      key: mergedCellKeyOf(rowIndex, rowStyleIndexOf(table.rowStyles, row), index),
      columnIndex: column,
      ...textContentOf(cellTextOf(cell, row, formats)),
      rowspan: spanning,
      colspan: columnSpan,
      style: cellStyleOf(target, table.columns[column], cell.align),
    };
  });
  return [...columns, ...merged].sort((a, b) => a.columnIndex - b.columnIndex);
}

/** 下段（lower）のセル。いつも文字で描き、文字の色と背景は列のものを使う。 */
function lowerCellsOf(target: RowTarget): BodyCell[] {
  const { table, formats, row, rowIndex, rowStyle } = target;
  return table.columns.flatMap((column, columnIndex): BodyCell[] =>
    column.lower === undefined || isMergedColumn(rowStyle?.mergedCells, columnIndex)
      ? []
      : [
          {
            key: cellKeyOf(`cell-${rowIndex}`, columnIndex, true),
            columnIndex,
            ...textContentOf(cellTextOf(column.lower, row, formats)),
            rowspan: undefined,
            colspan: undefined,
            style: cellStyleOf(target, column, column.lower.align),
          },
        ],
  );
}

/** セルの中身。 */
type CellContent = Pick<BodyCell, 'text' | 'barcode' | 'image' | 'linear'>;

/** 文字のセルの中身。 */
function textContentOf(text: string): CellContent {
  return { text, barcode: undefined, image: undefined, linear: false };
}

/** 上段（列そのもの）のセルの中身。 */
function upperCellOf(column: TableColumn, row: Row, formats: NamedFormats): CellContent {
  if (column.barcode !== undefined) {
    const value = cellBarcodeValueOf(column, row, formats);
    const heightMm = column.barcode.heightMm ?? DEFAULTS.tableBarcodeHeightMm;
    return {
      ...textContentOf(''),
      barcode: value === '' ? undefined : columnBarcodeOf(column.barcode, value, { heightMm }),
      linear: !isTwoDimensional(column.barcode.symbology),
    };
  }
  if (column.image !== undefined) {
    const path = cellImagePathOf(column, row);
    return {
      ...textContentOf(''),
      image: path === '' ? undefined : columnImageOf(column.image, path),
    };
  }
  return textContentOf(cellTextOf(column, row, formats));
}
