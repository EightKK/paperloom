import {
  evaluateCondition,
  formatValue,
  resolveFieldValue,
  resolveRowValue,
  type BarcodeComponent,
  type FixedTableColumn,
  type NamedFormats,
  type RenderScope,
  type RowTextSpec,
  type Row,
  type TableColumn,
  type TextComponent,
  type Watermark,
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

/** 固定の文言（text）か参照（field）を持つもの。barcode 部品と透かし。 */
interface PlainSource {
  readonly text?: string | undefined;
  readonly field?: string | undefined;
}

/** 固定の文言か、参照した値をそのまま文字にしたもの。書式は使わない。値がなければ空文字。 */
function plainTextOf(source: PlainSource, scope: RenderScope): string {
  if (source.text !== undefined) {
    return source.text;
  }
  const value = source.field === undefined ? null : resolveFieldValue(source.field, scope);
  return value === null ? '' : String(value);
}

/** バーコードにする値。表示用の書式は使わず、値をそのまま文字にする。 */
export function barcodeValueOf(component: BarcodeComponent, scope: RenderScope): string {
  return plainTextOf(component, scope);
}

/**
 * 透かしの文言。when を満たさないときと、値が空のときは空文字（透かしを描かない）。
 * 書式は使わず、値をそのまま文字にする（「控」「再発行」などの文言を部ごとに出す）。
 */
export function watermarkTextOf(watermark: Watermark, scope: RenderScope): string {
  if (watermark.when !== undefined && !evaluateCondition(watermark.when, scope)) {
    return '';
  }
  return plainTextOf(watermark, scope);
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

/**
 * 表の列に描く画像のパス。書式も前後の文言も使わず、値をそのまま使う（image 部品の field と同じ）。
 * 値が空か文字でなければ空文字を返す（その行には画像を描かない）。
 */
export function cellImagePathOf(column: TableColumn, row: Row): string {
  const value = resolveRowValue(row, column.field);
  return typeof value === 'string' ? value : '';
}

/** 表のセルとグループの見出しの文字。列の段（上段＝列そのもの、下段＝lower）か見出しの、書式と前後の文言を当てる。 */
export function cellTextOf(cell: RowTextSpec, row: Row, formats: NamedFormats = {}): string {
  return formatValue(resolveRowValue(row, cell.field), cell, formats);
}
