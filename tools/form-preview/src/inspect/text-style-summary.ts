import {
  DEFAULTS,
  type Component,
  type FixedTableComponent,
  type FontKey,
  type FormDefinition,
  type TableComponent,
  type TextComponent,
} from '@paperloom/core';

/**
 * 部品の文字の設定を、描画するときの値（省略した項目は既定値）にまとめる。
 * 描画（@paperloom/vue）が決める値をプレビューでもう一度求めているので、描画の決まりを変えたらここも合わせる。
 * 写している決まりは次のとおり。既定値は、描画と同じく @paperloom/core の DEFAULTS から取る。
 * - text：packages/vue/src/components/nodes/TextNode.vue（fit・fontPt・minFontPt）と
 *   packages/vue/src/layout/text-style.ts（lineHeight・align・writingMode・太字）
 * - table・fixedTable：packages/vue/src/components/nodes/TableNode.vue・FixedTableNode.vue（fontPt・縮小の下限）と
 *   packages/vue/src/layout/fixed-table-cells.ts（列の fit）、packages/vue/src/paperloom.css（fixedTable のセルの
 *   行の高さ。.pl-cell__content）
 */

/**
 * 固定行数の表のセルの行の高さ（文字の大きさに対する倍率）。定義では変えられず、描画が決める
 * （paperloom.css の .pl-cell__content と、Java の FixedTableDrawer の CELL_LINE_HEIGHT）。
 */
const FIXED_TABLE_CELL_LINE_HEIGHT = 1.15;

/** 文字の収め方。 */
export type TextFit = NonNullable<TextComponent['fit']>;

/** 横方向の揃え。 */
export type TextAlign = NonNullable<TextComponent['align']>;

export interface TextStyleSummary {
  readonly font: FontKey;
  /** 部品か帳票定義で書体を指定したか。指定がなければアプリの既定（ゴシック）になる。 */
  readonly isFontSpecified: boolean;
  readonly fontPt: number;
  readonly bold: boolean;
  readonly fit: TextFit;
  readonly minFontPt: number;
  readonly align: TextAlign;
  readonly lineHeight: number;
  readonly isVertical: boolean;
}

/** 文字を描く部品（text・table・fixedTable）の文字の設定。ほかの部品は undefined。 */
export function textStyleOf(
  component: Component,
  definition: FormDefinition,
): TextStyleSummary | undefined {
  if (component.type === 'text') {
    return textComponentStyleOf(component, definition);
  }
  if (component.type === 'table' || component.type === 'fixedTable') {
    return tableStyleOf(component, definition);
  }
  return undefined;
}

function textComponentStyleOf(
  component: TextComponent,
  definition: FormDefinition,
): TextStyleSummary {
  const fontPt = component.fontPt ?? DEFAULTS.fontPt;
  return {
    ...fontOf(component.font, definition),
    fontPt,
    bold: component.bold === true,
    fit: component.fit ?? DEFAULTS.textFit,
    // 描画（core の findFittingSize）と同じく、下限が文字の大きさを超えるときは文字の大きさで止める。
    minFontPt: Math.min(component.minFontPt ?? DEFAULTS.shrinkMinFontPt, fontPt),
    align: component.align ?? DEFAULTS.horizontalAlign,
    lineHeight: component.lineHeight ?? DEFAULTS.lineHeight,
    isVertical: (component.writingMode ?? DEFAULTS.writingMode) === 'vertical',
  };
}

/**
 * 表全体の文字の設定。列ごとの収め方と揃えは列（ColumnSummary）に出すので、ここでは表全体の既定を出す。
 * 表は表全体の太字と行の高さを指定できない（太字は rowStyles で行ごとに変える）ので、太字にせず、行の高さは
 * 描画が使う値（table は既定、fixedTable はセルの行の高さ）にする。
 */
function tableStyleOf(
  component: TableComponent | FixedTableComponent,
  definition: FormDefinition,
): TextStyleSummary {
  const fontPt = component.fontPt ?? DEFAULTS.tableFontPt;
  return {
    ...fontOf(component.font, definition),
    fontPt,
    bold: false,
    // table のセルはいつも折り返す（収め方を選べない）。fixedTable は列ごとに選べ、省略すると既定の収め方。
    fit: component.type === 'fixedTable' ? DEFAULTS.fixedTableCellFit : 'wrap',
    minFontPt: Math.min(DEFAULTS.shrinkMinFontPt, fontPt),
    align: DEFAULTS.horizontalAlign,
    lineHeight:
      component.type === 'fixedTable' ? FIXED_TABLE_CELL_LINE_HEIGHT : DEFAULTS.lineHeight,
    isVertical: false,
  };
}

/** 書体を省略したときは、アプリの既定（PaperloomDocument の fontFamily。ゴシック）になる。 */
function fontOf(
  font: FontKey | undefined,
  definition: FormDefinition,
): Pick<TextStyleSummary, 'font' | 'isFontSpecified'> {
  const specified = font ?? definition.font;
  return { font: specified ?? DEFAULTS.font, isFontSpecified: specified !== undefined };
}
