import { DEFAULTS, type FormDefinition } from '@paperloom/core';
import { describeComponent, type ComponentSummary } from './describe-component.js';
import { valueAtPointer } from './json-pointer.js';
import { estimateCapacity, type TextCapacity } from './text-capacity.js';

/**
 * 描画した帳票の要素（data-pl-path の付いた要素）を測り、画面に重ねる枠の情報を作る。
 * 位置は描画結果から取るので、stack・row で流し込んだ部品や回した部品でも実際の場所に重なる。
 */

export interface PixelBox {
  readonly x: number;
  readonly y: number;
  readonly width: number;
  readonly height: number;
}

export interface OverlayItem {
  readonly key: string;
  readonly path: string;
  readonly summary: ComponentSummary;
  /** 帳票（.pl-document）の左上からの位置と大きさ（等倍の px）。 */
  readonly box: PixelBox;
  /** 用紙の左上からの位置と大きさ（mm）。 */
  readonly boxMm: PixelBox;
  /** 何ページ目（ラベル用紙では何枚目）か。1から数える。 */
  readonly pageNumber: number;
  /** 表示している文字。文字を描かない部品では undefined。 */
  readonly text: string | undefined;
  /** 入る文字数の目安（指定した文字の大きさで）。 */
  readonly capacity: TextCapacity | undefined;
  /** shrink で下限まで縮めたときに入る文字数の目安。 */
  readonly shrinkCapacity: TextCapacity | undefined;
  /** 表の列ごとの、1つのセルに入る文字数の目安。 */
  readonly columnCapacities: readonly (TextCapacity | undefined)[];
}

const PX_PER_MM = 96 / 25.4;
const PX_PER_PT = 96 / 72;
/** 全角・半角の幅を測るときの見本の文字。半角は帳票に多い数字で測る。 */
const FULL_WIDTH_SAMPLE = 'あ';
const HALF_WIDTH_SAMPLE = '0';

/**
 * 帳票の要素を測る。
 * @param root PaperloomDocument の要素（.pl-document）
 * @param scale 画面での拡大率。測った位置を等倍に戻すのに使う
 */
export function measureDocument(
  root: HTMLElement,
  definition: FormDefinition,
  scale: number,
): OverlayItem[] {
  const rootRect = root.getBoundingClientRect();
  const sheets = Array.from(root.querySelectorAll('.pl-sheet'));
  const elements = Array.from(root.querySelectorAll('[data-pl-path]'));
  return elements.flatMap((element, index): OverlayItem[] => {
    const path = element.getAttribute('data-pl-path') ?? '';
    const summary = describeComponent(definition, path);
    if (summary === undefined) return [];
    const sheet = element.closest('.pl-sheet');
    const rect = element.getBoundingClientRect();
    return [
      {
        key: String(index),
        path,
        summary,
        box: relativeBox(rect, rootRect, scale, 1),
        boxMm: relativeBox(rect, sheet?.getBoundingClientRect() ?? rootRect, scale, PX_PER_MM),
        pageNumber: sheet === null ? 1 : sheets.indexOf(sheet) + 1,
        ...textInfoOf(element, summary, definition),
      },
    ];
  });
}

function relativeBox(rect: DOMRect, origin: DOMRect, scale: number, unitPx: number): PixelBox {
  const factor = scale * unitPx;
  return {
    x: (rect.left - origin.left) / factor,
    y: (rect.top - origin.top) / factor,
    width: rect.width / factor,
    height: rect.height / factor,
  };
}

type TextInfo = Pick<OverlayItem, 'text' | 'capacity' | 'shrinkCapacity' | 'columnCapacities'>;

const NO_TEXT: TextInfo = {
  text: undefined,
  capacity: undefined,
  shrinkCapacity: undefined,
  columnCapacities: [],
};

function textInfoOf(
  element: Element,
  summary: ComponentSummary,
  definition: FormDefinition,
): TextInfo {
  if (!(element instanceof HTMLElement) || summary.textStyle === undefined) return NO_TEXT;
  if (summary.type === 'text') return textComponentInfo(element, summary);
  if (summary.type === 'table')
    return { ...NO_TEXT, columnCapacities: tableColumns(element, summary) };
  if (summary.type === 'fixedTable') {
    return { ...NO_TEXT, columnCapacities: fixedTableColumns(element, summary, definition) };
  }
  return NO_TEXT;
}

function textComponentInfo(element: HTMLElement, summary: ComponentSummary): TextInfo {
  const style = summary.textStyle;
  const text = element.querySelector('.pl-text__content, .pl-cells')?.textContent ?? '';
  const cells = summary.json['cells'];
  if (style === undefined) return NO_TEXT;
  if (isCells(cells)) {
    // 桁枠は1枠に1文字。全角・半角に関係なく枠の数だけ入る。
    const capacity = { fullPerLine: cells.count, halfPerLine: cells.count, lines: 1 };
    return { ...NO_TEXT, text, capacity };
  }
  const size = innerSizeOf(element);
  // 高さの決まった枠（box の中か heightMm あり）だけ、描画側がはみ出しを確かめる。その枠では行数も決まる。
  const isHeightFixed =
    style.fit !== 'wrap' || element.getAttribute('data-pl-check') === 'overflow';
  const capacityAt = (fontPt: number): TextCapacity => {
    const fontPx = fontPt * PX_PER_PT;
    const widths = measureCharacterWidths(getComputedStyle(element).fontFamily, fontPx, style.bold);
    return estimateCapacity({
      widthPx: size.width,
      heightPx: isHeightFixed ? size.height : undefined,
      fullWidthPx: widths.full,
      halfWidthPx: widths.half,
      lineHeightPx: fontPx * style.lineHeight,
      isSingleLine: style.fit === 'shrink' || style.fit === 'clip',
      isVertical: style.isVertical,
    });
  };
  return {
    text,
    capacity: capacityAt(style.fontPt),
    shrinkCapacity:
      style.fit === 'shrink' || style.fit === 'wrapShrink'
        ? capacityAt(style.minFontPt)
        : undefined,
    columnCapacities: [],
  };
}

function isCells(value: unknown): value is { readonly count: number } {
  return (
    typeof value === 'object' &&
    value !== null &&
    'count' in value &&
    typeof value.count === 'number'
  );
}

/** 流し込み型の表。列の幅は見出しのセルを測る。セルは折り返すので行数は決まらない。 */
function tableColumns(
  element: HTMLElement,
  summary: ComponentSummary,
): (TextCapacity | undefined)[] {
  const headers = Array.from(element.querySelectorAll<HTMLElement>('thead th'));
  const fontPx = (summary.textStyle?.fontPt ?? DEFAULTS.tableFontPt) * PX_PER_PT;
  const widths = measureCharacterWidths(getComputedStyle(element).fontFamily, fontPx, false);
  return summary.columns.map((column, index) => {
    const header = headers[index];
    if (header === undefined || column.barcode !== undefined) return undefined;
    return estimateCapacity({
      widthPx: innerSizeOf(header).width,
      heightPx: undefined,
      fullWidthPx: widths.full,
      halfWidthPx: widths.half,
      lineHeightPx: fontPx * DEFAULTS.lineHeight,
      isSingleLine: false,
      isVertical: false,
    });
  });
}

/** 固定行数の表。列の幅は定義の widthMm から、セルの内側の余白を除いて求める。1行に収める。 */
function fixedTableColumns(
  element: HTMLElement,
  summary: ComponentSummary,
  definition: FormDefinition,
): (TextCapacity | undefined)[] {
  const component = valueAtPointer(definition, summary.path);
  if (typeof component !== 'object' || component === null || !('columns' in component)) return [];
  const columns = component.columns as readonly { readonly widthMm?: number }[];
  const fontPx = (summary.textStyle?.fontPt ?? DEFAULTS.tableFontPt) * PX_PER_PT;
  const widths = measureCharacterWidths(getComputedStyle(element).fontFamily, fontPx, false);
  const paddingPx = DEFAULTS.tableCellPaddingMm * 2 * PX_PER_MM;
  return summary.columns.map((column, index) => {
    const widthMm = columns[index]?.widthMm;
    if (widthMm === undefined || column.barcode !== undefined) return undefined;
    return estimateCapacity({
      widthPx: widthMm * PX_PER_MM - paddingPx,
      heightPx: undefined,
      fullWidthPx: widths.full,
      halfWidthPx: widths.half,
      lineHeightPx: fontPx * DEFAULTS.lineHeight,
      isSingleLine: true,
      isVertical: false,
    });
  });
}

/**
 * 要素の内側の大きさ（等倍の px）。画面の拡大（transform）や回転の影響を受けないよう、
 * getBoundingClientRect ではなく計算済みのスタイルの値を使う（小数まで取れる）。
 */
function innerSizeOf(element: HTMLElement): { width: number; height: number } {
  const style = getComputedStyle(element);
  const px = (value: string) => Number.parseFloat(value) || 0;
  const isBorderBox = style.boxSizing === 'border-box';
  const horizontal =
    px(style.paddingLeft) +
    px(style.paddingRight) +
    px(style.borderLeftWidth) +
    px(style.borderRightWidth);
  const vertical =
    px(style.paddingTop) +
    px(style.paddingBottom) +
    px(style.borderTopWidth) +
    px(style.borderBottomWidth);
  return {
    width: px(style.width) - (isBorderBox ? horizontal : 0),
    height: px(style.height) - (isBorderBox ? vertical : 0),
  };
}

let canvasContext: CanvasRenderingContext2D | null | undefined;

/** 書体と大きさを指定して、全角・半角1文字の幅（px）を測る。 */
function measureCharacterWidths(
  fontFamily: string,
  fontPx: number,
  isBold: boolean,
): { full: number; half: number } {
  canvasContext ??= document.createElement('canvas').getContext('2d');
  if (canvasContext === null) {
    return { full: fontPx, half: fontPx / 2 };
  }
  canvasContext.font = `${isBold ? 700 : 400} ${fontPx}px ${fontFamily}`;
  return {
    full: canvasContext.measureText(FULL_WIDTH_SAMPLE).width,
    half: canvasContext.measureText(HALF_WIDTH_SAMPLE).width,
  };
}
