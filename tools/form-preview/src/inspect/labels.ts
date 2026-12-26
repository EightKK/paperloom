import { FONTS, type ComponentType, type FontKey, type ResolvedOverride } from '@paperloom/core';
import type { GeometryKey } from './describe-component.js';
import type { TextAlign, TextFit } from './text-style-summary.js';

/**
 * 帳票定義の値（部品の種類・収め方・揃えなど）を、画面に出す日本語の名前にする表。
 */

/** 部品の種類の名前。 */
export const TYPE_LABELS: Readonly<Record<ComponentType, string>> = {
  box: '座標の領域',
  stack: '縦並び',
  row: '横並び',
  text: '文字',
  line: '線',
  rect: '四角形',
  rule: '横線',
  spacer: '空白',
  image: '画像',
  barcode: 'バーコード',
  table: '表',
  fixedTable: '固定行数の表',
};

/** 表のセルの名前。部品ではないが、部品と同じように枠を出して選べる。 */
export const CELL_TYPE_LABELS = {
  cell: '表のセル',
  headerCell: '表の見出し',
  groupHeader: 'グループの見出し',
} as const;

/** 文字の収め方（fit）。定義に書く値も添える。 */
export const FIT_LABELS: Readonly<Record<TextFit, string>> = {
  wrap: '折り返す（wrap）',
  shrink: '1行のまま縮小（shrink）',
  clip: '1行のまま切る（clip）',
  wrapShrink: '折り返してから縮小（wrapShrink）',
};

/** 横方向の揃え（align）。 */
export const ALIGN_LABELS: Readonly<Record<TextAlign, string>> = {
  left: '左',
  center: '中央',
  right: '右',
  distribute: '均等割付',
};

/** 定義に書く位置と大きさの項目。 */
export const GEOMETRY_LABELS: Readonly<Record<GeometryKey, string>> = {
  xMm: 'x',
  yMm: 'y',
  widthMm: '幅',
  heightMm: '高さ',
  weight: '比率',
};

/** 派生定義で変えられる属性の名前。 */
export const OVERRIDE_LABELS: Readonly<Record<ResolvedOverride['attribute'], string>> = {
  xMm: '左端の位置（mm）',
  yMm: '上端の位置（mm）',
  widthMm: '幅（mm）',
  heightMm: '高さ（mm）',
  weight: '幅の比率',
  toXMm: '終点の左からの位置（mm）',
  toYMm: '終点の上からの位置（mm）',
  fontPt: '文字の大きさ（pt）',
  minFontPt: '縮小の下限（pt）',
  headerFontPt: '見出しの文字の大きさ（pt）',
  textFontPt: 'バーコードの下の文字の大きさ（pt）',
  src: '画像のファイル',
  alt: '画像の説明',
};

/**
 * 書体の表示名。
 *
 * @example fontNameOf('gothic') // 'BIZ UDGothic'
 */
export function fontNameOf(font: FontKey): string {
  return FONTS[font].family;
}
