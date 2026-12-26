import {
  DEFAULTS,
  findRowStyle,
  hasLowerCells,
  isTwoDimensional,
  planTableRows,
  resolveLabel,
  type BarcodeComponent,
  type NamedFormats,
  type PlannedRow,
  type Row,
  type TableColumn,
  type TableComponent,
} from '@paperloom/core';
import type { CSSProperties } from 'vue';
import { cellBarcodeValueOf, cellTextOf } from '../values/component-text.js';
import { columnBarcodeOf } from './column-barcode.js';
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

/** 上下2段をつなぐセルの rowspan。 */
const SPANNING_ROWS = 2;

/** 描画の記録（diagnostics/collect-render-trace.ts）がセルを見分ける名前。下段は -lower を付ける。 */
export function cellKeyOf(row: string, columnIndex: number, tierIndex: number): string {
  return `${row}-${columnIndex}${tierIndex > 0 ? '-lower' : ''}`;
}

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
  const isTwoTier = hasLowerCells(table);
  return (row, rowIndex) => {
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
    return { index: rowIndex, tiers, isStriped: rowIndex % 2 === 1 };
  };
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
  const heightMm = spec.heightMm ?? DEFAULTS.tableBarcodeHeightMm;
  return {
    text: '',
    barcode: value === '' ? undefined : columnBarcodeOf(spec, value, { heightMm }),
    linear: !isTwoDimensional(spec.symbology),
  };
}
