import {
  isTwoDimensional,
  type BarcodeComponent,
  type FixedTableComponent,
  type NamedFormats,
  type Row,
} from '@paperloom/core';
import { fixedTableTextsOf, hiddenCellsOf } from './fixed-table-cells.js';
import { tierBoxesOf, type FixedTableLayout } from './fixed-table-layout.js';

/** 列の値をバーコードで描くセル。BarcodeNode に渡す部品の形にする。 */
export interface FixedTableBarcode {
  readonly key: string;
  readonly columnIndex: number;
  readonly node: BarcodeComponent;
}

/** バーコードとセルの縁の間隔（mm）。1次元バーコードは読み取りに要る余白（クワイエットゾーン）を取る。 */
const BARCODE_INSET_MM = { linear: { x: 2, y: 0.8 }, square: { x: 0.8, y: 0.8 } } as const;

/**
 * バーコードを描く列の、データのある行のセル。値が空の行には描かない。
 * 下段のある列では上段（行の高さの半分）に描く。下段はいつも文字。
 */
export function fixedTableBarcodes(
  table: FixedTableComponent,
  layout: FixedTableLayout,
  rows: readonly Row[],
  formats: NamedFormats = {},
): FixedTableBarcode[] {
  const texts = fixedTableTextsOf(table, rows, formats);
  const hidden = hiddenCellsOf(table, texts);
  return rows.flatMap((_, rowIndex) =>
    table.columns.flatMap((column, columnIndex): FixedTableBarcode[] => {
      const spec = column.barcode;
      const value = texts[rowIndex]?.[columnIndex]?.upper ?? '';
      const box = layout.columns[columnIndex];
      if (spec === undefined || value === '' || box === undefined) return [];
      if (hidden[rowIndex]?.[columnIndex] === true) return [];
      const cell = tierBoxesOf(box, layout.rowTopsMm[rowIndex] ?? 0, table.rowHeightMm).upper;
      const inset = isTwoDimensional(spec.symbology)
        ? BARCODE_INSET_MM.square
        : BARCODE_INSET_MM.linear;
      const node: BarcodeComponent = {
        type: 'barcode',
        symbology: spec.symbology,
        text: value,
        showText: spec.showText,
        textFontPt: spec.textFontPt,
        errorCorrection: spec.errorCorrection,
        xMm: cell.xMm + inset.x,
        yMm: cell.yMm + inset.y,
        widthMm: cell.widthMm - inset.x * 2,
        heightMm: cell.heightMm - inset.y * 2,
      };
      return [{ key: `barcode-${rowIndex}-${columnIndex}`, columnIndex, node }];
    }),
  );
}
