import { DEFAULTS } from '@paperloom/core';
import { CSS_PX_PER_MM, CSS_PX_PER_PT } from './css-pixels.js';
import type { ColumnSummary, ComponentSummary } from './describe-component.js';
import type { TextStyleSummary } from './text-style-summary.js';
import { estimateCapacity, type TextBoxMetrics, type TextCapacity } from './text-capacity.js';

/**
 * 部品に入る文字数の目安を、描画した画面で測った値から決める。
 * どの文字の大きさ・どの幅で数えるか、行数を数えるかの決まりをここに置き、画面を測る処理（measure-sheet.ts）
 * から分ける。画面に依存しないのでテストできる。
 */

/** 全角・半角1文字の幅（px）。 */
export interface CharacterWidths {
  readonly full: number;
  readonly half: number;
}

/** 文字の大きさ（px）と太字かを受け取り、全角・半角1文字の幅を返す。画面（canvas）で測る。 */
export type MeasureCharacterWidths = (fontPx: number, isBold: boolean) => CharacterWidths;

/** 描画した文字の枠を測った値。 */
export interface MeasuredTextBox {
  /** 枠の内側の幅（等倍の px）。 */
  readonly widthPx: number;
  /** 枠の内側の高さ（等倍の px）。 */
  readonly heightPx: number;
  /**
   * 描画側がはみ出しを確かめている枠か（data-pl-check="overflow"）。高さの決まった枠（box の中か heightMm あり）
   * に付く。clip の枠は切ることを選んでいるので付かない（TextNode.vue）。
   */
  readonly isOverflowChecked: boolean;
}

export interface TextCapacities {
  /** 指定した文字の大きさで入る目安。 */
  readonly capacity: TextCapacity;
  /** shrink・wrapShrink で、縮小の下限まで縮めたときに入る目安。ほかの収め方では undefined。 */
  readonly shrinkCapacity: TextCapacity | undefined;
}

/**
 * 文字の部品（text）に入る目安。
 *
 * @example textCapacitiesOf(style, { widthPx: 120, heightPx: 50, isOverflowChecked: true }, measure)
 */
export function textCapacitiesOf(
  style: TextStyleSummary,
  box: MeasuredTextBox,
  measure: MeasureCharacterWidths,
): TextCapacities {
  // 描いた枠の高さを使う（行数を数える）のは、fit が wrap 以外の枠と、描画側がはみ出しを確かめる枠
  // （box の中か heightMm あり。高さが決まっている）。shrink・clip は1行に収めるので、高さは縦書きの行の長さに
  // だけ効く。wrapShrink は、stack・row の中で高さを決めていなくても、描いた枠の高さ（今の印字データで
  // 決まる）で行数を数える。行数を数えないのは、stack・row の中で高さを決めていない wrap の枠だけ。
  const isHeightFixed = style.fit !== 'wrap' || box.isOverflowChecked;
  const capacityAt = (fontPt: number): TextCapacity => {
    const fontPx = fontPt * CSS_PX_PER_PT;
    const widths = measure(fontPx, style.bold);
    return estimateCapacity({
      widthPx: box.widthPx,
      heightPx: isHeightFixed ? box.heightPx : undefined,
      fullWidthPx: widths.full,
      halfWidthPx: widths.half,
      lineHeightPx: fontPx * style.lineHeight,
      isSingleLine: style.fit === 'shrink' || style.fit === 'clip',
      isVertical: style.isVertical,
    });
  };
  const shrinks = style.fit === 'shrink' || style.fit === 'wrapShrink';
  return {
    capacity: capacityAt(style.fontPt),
    shrinkCapacity: shrinks ? capacityAt(style.minFontPt) : undefined,
  };
}

/** 桁枠（cells）の枠の数。桁枠でなければ undefined。 */
export function cellCountOf(summary: Pick<ComponentSummary, 'json'>): number | undefined {
  const cells = summary.json['cells'];
  return isCells(cells) ? cells.count : undefined;
}

function isCells(value: unknown): value is { readonly count: number } {
  return (
    typeof value === 'object' &&
    value !== null &&
    'count' in value &&
    typeof value.count === 'number'
  );
}

/** 桁枠に入る目安。桁枠は1枠に1文字なので、全角・半角に関係なく枠の数だけ入る。 */
export function cellsCapacityOf(count: number): TextCapacity {
  return { fullPerLine: count, halfPerLine: count, lines: 1 };
}

/**
 * 流し込み型の表（table）の列ごとの、1つのセルに入る目安。
 * 列の幅は、描画した見出しのセルの内側の幅（headerWidthsPx。列と同じ順）を使う。セルは折り返すので行数は決まらない。
 * バーコード・画像の列と、見出しのセルがない列は undefined。
 */
export function flowTableCapacitiesOf(
  columns: readonly ColumnSummary[],
  style: TextStyleSummary,
  headerWidthsPx: readonly (number | undefined)[],
  measure: MeasureCharacterWidths,
): (TextCapacity | undefined)[] {
  const cell = cellMetricsOf(style, measure);
  return columns.map((column, index) => {
    const widthPx = headerWidthsPx[index];
    if (widthPx === undefined || column.barcode !== undefined || column.isImage) return undefined;
    return estimateCapacity({ ...cell, widthPx, isSingleLine: false });
  });
}

/**
 * 固定行数の表（fixedTable）の列ごとの、1つのセルに入る目安。
 * 列の幅は定義の widthMm から、セルの内側の余白を除いて求める。fit が wrapShrink の列は、text の wrapShrink と
 * 同じく、セルの高さ（定義の行の高さから求めた cellHeightMm）で行数を数える。ほかの収め方の列は1行に収める。
 * バーコードの列は undefined。
 */
export function fixedTableCapacitiesOf(
  columns: readonly ColumnSummary[],
  style: TextStyleSummary,
  measure: MeasureCharacterWidths,
): (TextCapacity | undefined)[] {
  const cell = cellMetricsOf(style, measure);
  // fixedTable はセルの余白を指定できず、描画（FixedTableNode.vue）はいつも既定の余白を使う。
  const paddingPx = DEFAULTS.tableCellPaddingMm * 2 * CSS_PX_PER_MM;
  return columns.map((column) => {
    if (column.widthMm === undefined || column.barcode !== undefined) return undefined;
    // セルは上下の余白を持たない（paperloom.css の .pl-cell）ので、セルの高さがそのまま文字に使える高さになる。
    const heightMm = column.fit === 'wrapShrink' ? column.cellHeightMm : undefined;
    return estimateCapacity({
      ...cell,
      widthPx: column.widthMm * CSS_PX_PER_MM - paddingPx,
      heightPx: heightMm === undefined ? undefined : heightMm * CSS_PX_PER_MM,
      isSingleLine: heightMm === undefined,
    });
  });
}

/**
 * 表のセルの、幅と収め方を除いた値。表の文字は横書き。セルの高さは、行数を数えるとき（fixedTable の
 * wrapShrink の列）だけ呼び出し側で渡す。
 */
function cellMetricsOf(
  style: TextStyleSummary,
  measure: MeasureCharacterWidths,
): Omit<TextBoxMetrics, 'widthPx' | 'isSingleLine'> {
  const fontPx = style.fontPt * CSS_PX_PER_PT;
  const widths = measure(fontPx, style.bold);
  return {
    heightPx: undefined,
    fullWidthPx: widths.full,
    halfWidthPx: widths.half,
    lineHeightPx: fontPx * style.lineHeight,
    isVertical: false,
  };
}
