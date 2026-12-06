import type { BarcodeComponent, TableColumn } from '@paperloom/core';

/** 表の列の barcode の指定。流し込み型の表（table）と固定行数の表（fixedTable）で同じ形。 */
export type ColumnBarcodeSpec = NonNullable<TableColumn['barcode']>;

/** バーコードを描く枠。table は高さだけ（幅と位置はセルに任せる）、fixedTable はセルの中の枠を渡す。 */
export type ColumnBarcodeFrame = Pick<BarcodeComponent, 'xMm' | 'yMm' | 'widthMm' | 'heightMm'>;

/**
 * 表の列の値を描くバーコードの部品（BarcodeNode に渡す形）。列の指定のどの項目をバーコードに渡すかを
 * 2種類の表で1か所にし、列の barcode に項目を足したときに片方だけ描かれないようにする。
 *
 * @example columnBarcodeOf({ symbology: 'code128' }, 'A-001', { heightMm: 8 })
 */
export function columnBarcodeOf(
  spec: ColumnBarcodeSpec,
  value: string,
  frame: ColumnBarcodeFrame,
): BarcodeComponent {
  return {
    type: 'barcode',
    symbology: spec.symbology,
    text: value,
    showText: spec.showText,
    textFontPt: spec.textFontPt,
    errorCorrection: spec.errorCorrection,
    ...frame,
  };
}
