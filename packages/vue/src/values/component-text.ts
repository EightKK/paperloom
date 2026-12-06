import {
  formatValue,
  resolveFieldValue,
  resolveRowValue,
  type BarcodeComponent,
  type ColumnCell,
  type FixedTableColumn,
  type NamedFormats,
  type RenderScope,
  type Row,
  type TableColumn,
  type TextComponent,
} from '@paperloom/core';

/**
 * 部品に表示する文字を決める。描画部品から計算を切り離し、画面なしでテストできるようにする。
 */

/** text 部品の文字。固定の文言（text）には書式や前後の文言を付けない。 */
export function textOf(
  component: TextComponent,
  scope: RenderScope,
  formats: NamedFormats = {},
): string {
  if (component.text !== undefined) {
    return component.text;
  }
  if (component.field === undefined) {
    return '';
  }
  return formatValue(resolveFieldValue(component.field, scope), component, formats);
}

/** バーコードにする値。表示用の書式は使わず、値をそのまま文字にする。 */
export function barcodeValueOf(component: BarcodeComponent, scope: RenderScope): string {
  if (component.text !== undefined) {
    return component.text;
  }
  const value = component.field === undefined ? null : resolveFieldValue(component.field, scope);
  return value === null ? '' : String(value);
}

/**
 * 表の列に描くバーコードの値。format だけを当て、prefix・suffix・emptyText は付けない。
 * 値が空なら空文字を返す（その行にはバーコードを描かない）。
 */
export function cellBarcodeValueOf(
  column: TableColumn | FixedTableColumn,
  row: Row,
  formats: NamedFormats = {},
): string {
  return formatValue(resolveRowValue(row, column.field), { format: column.format }, formats);
}

/** 表のセルの文字。列の段（上段＝列そのもの、下段＝lower）の書式と前後の文言を当てる。 */
export function cellTextOf(cell: ColumnCell, row: Row, formats: NamedFormats = {}): string {
  return formatValue(resolveRowValue(row, cell.field), cell, formats);
}
