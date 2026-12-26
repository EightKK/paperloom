import {
  findRepeatedCells,
  findRowStyle,
  isMergedColumn,
  type FixedTableComponent,
  type FixedTableRowStyle,
  type NamedFormats,
  type Row,
} from '@paperloom/core';
import { cellBarcodeValueOf, cellTextOf } from '../values/component-text.js';

/**
 * 固定行数の表の本体（データのある行）の、行ごと・列ごとの表示の文字と、hideRepeated で隠すセル。
 * セルの位置と書式は fixed-table-cells.ts、バーコードは fixed-table-barcodes.ts で、ここで決めたものから作る。
 */

/** 1つの行の1つの列の表示の文字。バーコードの列の上段は、バーコードにする値。下段のない列は lower がない。 */
export interface ColumnTexts {
  readonly upper: string;
  readonly lower: string | undefined;
}

/**
 * 表の本体の、行ごと・列ごとの表示の文字と、hideRepeated で表示しないセル。文字のセル（fixedTableCells）と
 * バーコード（fixedTableBarcodes）が同じものを使い、どのセルを隠すかが2つの間でずれないようにする。
 */
export interface FixedTableBody {
  readonly rows: readonly Row[];
  readonly texts: readonly (readonly ColumnTexts[])[];
  readonly hidden: readonly (readonly boolean[])[];
  /** 行ごとの、行の書式（rowStyles）。 */
  readonly rowStyles: readonly (FixedTableRowStyle | undefined)[];
  /** 行ごとの、横に結合したセルの表示の文字。 */
  readonly mergedTexts: readonly (readonly string[])[];
}

/**
 * 表の本体（データのある行）の表示の文字と、隠すセルを決める。
 *
 * @example fixedTableBodyOf(table, scope.page?.rows ?? [], definition.formats)
 */
export function fixedTableBodyOf(
  table: FixedTableComponent,
  rows: readonly Row[],
  formats: NamedFormats = {},
): FixedTableBody {
  const texts = fixedTableTextsOf(table, rows, formats);
  const rowStyles = rows.map((row) => findRowStyle(table.rowStyles, row));
  const mergedTexts = rows.map((row, index) =>
    (rowStyles[index]?.mergedCells ?? []).map((cell) => cellTextOf(cell, row, formats)),
  );
  return { rows, texts, hidden: hiddenCellsOf(table, texts, rowStyles), rowStyles, mergedTexts };
}

/** 行ごと・列ごとの表示の文字。バーコードの列の上段は、バーコードにする値（format だけを当てたもの）。 */
function fixedTableTextsOf(
  table: FixedTableComponent,
  rows: readonly Row[],
  formats: NamedFormats,
): ColumnTexts[][] {
  return rows.map((row) =>
    table.columns.map((column) => ({
      upper:
        column.barcode === undefined
          ? cellTextOf(column, row, formats)
          : cellBarcodeValueOf(column, row, formats),
      lower: column.lower === undefined ? undefined : cellTextOf(column.lower, row, formats),
    })),
  );
}

/**
 * hideRepeated で表示しないセル（上段と下段をまとめて隠す）。hideRepeated の列がなければ計算しない。
 * 下段のある列は、上段と下段の組で前の行と比べる。横に結合したセルの範囲に入る列は、描かないので null にする。
 */
function hiddenCellsOf(
  table: FixedTableComponent,
  texts: readonly (readonly ColumnTexts[])[],
  rowStyles: FixedTableBody['rowStyles'],
): boolean[][] {
  const flags = table.columns.map((column) => column.hideRepeated === true);
  if (!flags.includes(true)) return [];
  return findRepeatedCells(
    flags,
    texts.map((row, rowIndex) =>
      row.map(({ upper, lower }, columnIndex) => {
        if (isMergedColumn(rowStyles[rowIndex]?.mergedCells, columnIndex)) return null;
        return lower === undefined ? upper : [upper, lower];
      }),
    ),
  );
}
