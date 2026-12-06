import {
  DEFAULTS,
  findRowStyle,
  hasLowerCells,
  isTwoDimensional,
  resolveLabel,
  type BarcodeComponent,
  type NamedFormats,
  type Row,
  type TableColumn,
  type TableComponent,
} from '@paperloom/core';
import type { CSSProperties } from 'vue';
import { cellBarcodeValueOf, cellTextOf } from '../values/component-text.js';
import { horizontalAlignStyle } from './text-style.js';

/**
 * 流し込み型の表（table）の見出しと行を、HTML の表の行（tr）とセル（th・td）の形にする。
 *
 * 2段の明細（下段 lower のある列がある表）では、見出しと1件の行をそれぞれ上段と下段の2つの tr にする。
 * 下段のない列は rowspan="2" で上下2段をつなぐ。上段の tr には改ページしない印（pl-table__upper）を付け、
 * 1件の上段と下段が別のページに分かれないようにする（rowspan のセルがない表でも分かれないように）。
 */

type CellStyle = Readonly<CSSProperties>;

/** 見出しのセル。 */
export interface HeaderCell {
  readonly columnIndex: number;
  readonly text: string;
  /** 上下2段をつなぐセル（2段の明細で、下段のない列）は 2。 */
  readonly rowspan: number | undefined;
  readonly style: CellStyle;
}

/** 行のセル。barcode の列は文字の代わりにバーコードを描く（値が空ならどちらも描かない）。 */
export interface BodyCell {
  readonly columnIndex: number;
  readonly text: string;
  readonly barcode: BarcodeComponent | undefined;
  /** 1次元バーコードのセル。読み取りに要る左右の余白（クワイエットゾーン）を広げる。 */
  readonly linear: boolean;
  readonly rowspan: number | undefined;
  readonly style: CellStyle;
}

/** 1件の行のうちの1つの tr。2段の明細では上段と下段の2つ、そうでなければ1つ。 */
export interface BodyTier {
  readonly cells: readonly BodyCell[];
  /** 2段の明細の上段（この tr の後では改ページしない）。 */
  readonly isUpper: boolean;
}

/** 1件の行。偶数件目（2件目・4件目…）は偶数行の背景（stripeFill）を敷く。 */
export interface BodyRecord {
  readonly tiers: readonly BodyTier[];
  readonly isStriped: boolean;
}

/** 上下2段をつなぐセルの rowspan。 */
const SPANNING_ROWS = 2;

/** 見出しの tr ごとのセル。2段の明細では上段・下段の2つ。 */
export function headerTiersOf(
  table: TableComponent,
  texts: Readonly<Record<string, string>>,
): HeaderCell[][] {
  const isTwoTier = hasLowerCells(table);
  const upper = table.columns.map((column, columnIndex) => ({
    columnIndex,
    text: resolveLabel(column.header, texts),
    rowspan: isTwoTier && column.lower === undefined ? SPANNING_ROWS : undefined,
    style: horizontalAlignStyle(column.align ?? DEFAULTS.horizontalAlign),
  }));
  if (!isTwoTier) return [upper];
  const lower = table.columns.flatMap((column, columnIndex): HeaderCell[] =>
    column.lower === undefined
      ? []
      : [
          {
            columnIndex,
            text: resolveLabel(column.lower.header, texts),
            rowspan: undefined,
            style: horizontalAlignStyle(column.lower.align ?? DEFAULTS.horizontalAlign),
          },
        ],
  );
  return [upper, lower];
}

/** 行（1件ずつ）の tr とセル。行の書式（rowStyles）は列の色と偶数行の背景より優先する。 */
export function bodyRecordsOf(
  table: TableComponent,
  rows: readonly Row[],
  formats: NamedFormats,
): BodyRecord[] {
  const isTwoTier = hasLowerCells(table);
  return rows.map((row, rowIndex) => {
    const rowStyle = findRowStyle(table.rowStyles, row);
    const styleOf: StyleOf = (column, align) => ({
      ...horizontalAlignStyle(align ?? DEFAULTS.horizontalAlign),
      color: rowStyle?.color ?? column.color,
      backgroundColor: rowStyle?.fill ?? column.backgroundColor,
      fontWeight: rowStyle?.bold === true ? 700 : undefined,
    });
    const upper = table.columns.map((column, columnIndex) => ({
      ...upperCellOf(column, row, formats),
      columnIndex,
      rowspan: isTwoTier && column.lower === undefined ? SPANNING_ROWS : undefined,
      style: styleOf(column, column.align),
    }));
    const tiers = isTwoTier
      ? [
          { cells: upper, isUpper: true },
          { cells: lowerCellsOf(table, row, formats, styleOf), isUpper: false },
        ]
      : [{ cells: upper, isUpper: false }];
    return { tiers, isStriped: rowIndex % 2 === 1 };
  });
}

/** 列と揃えから、行の書式を当てたセルの書式を作る。 */
type StyleOf = (column: TableColumn, align: TableColumn['align']) => CellStyle;

/** 下段（lower）のセル。いつも文字で描き、文字の色と背景は列のものを使う。 */
function lowerCellsOf(
  table: TableComponent,
  row: Row,
  formats: NamedFormats,
  styleOf: StyleOf,
): BodyCell[] {
  return table.columns.flatMap((column, columnIndex): BodyCell[] =>
    column.lower === undefined
      ? []
      : [
          {
            columnIndex,
            text: cellTextOf(column.lower, row, formats),
            barcode: undefined,
            linear: false,
            rowspan: undefined,
            style: styleOf(column, column.lower.align),
          },
        ],
  );
}

/** 上段（列そのもの）のセルの中身。 */
function upperCellOf(
  column: TableColumn,
  row: Row,
  formats: NamedFormats,
): Pick<BodyCell, 'text' | 'barcode' | 'linear'> {
  const spec = column.barcode;
  if (spec === undefined) {
    return { text: cellTextOf(column, row, formats), barcode: undefined, linear: false };
  }
  const value = cellBarcodeValueOf(column, row, formats);
  const barcode: BarcodeComponent = {
    type: 'barcode',
    symbology: spec.symbology,
    text: value,
    heightMm: spec.heightMm ?? DEFAULTS.tableBarcodeHeightMm,
    showText: spec.showText,
    textFontPt: spec.textFontPt,
    errorCorrection: spec.errorCorrection,
  };
  return {
    text: '',
    barcode: value === '' ? undefined : barcode,
    linear: !isTwoDimensional(spec.symbology),
  };
}
