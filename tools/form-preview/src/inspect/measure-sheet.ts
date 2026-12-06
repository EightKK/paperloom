import type { FormDefinition } from '@paperloom/core';
import {
  cellCountOf,
  cellsCapacityOf,
  fixedTableCapacitiesOf,
  flowTableCapacitiesOf,
  textCapacitiesOf,
  type CharacterWidths,
  type MeasureCharacterWidths,
} from './component-capacity.js';
import { CSS_PX_PER_MM } from './css-pixels.js';
import { describeComponent, type ComponentSummary } from './describe-component.js';
import type { TextCapacity } from './text-capacity.js';
import type { TextStyleSummary } from './text-style-summary.js';
import { VUE_DOM } from './vue-dom.js';

/**
 * 描画した帳票の要素（data-pl-path の付いた要素）を測り、画面に重ねる枠の情報を作る。
 * 位置は描画結果から取るので、stack・row で流し込んだ部品や回した部品でも実際の場所に重なる。
 * 測った値から入る文字数を決める決まりは component-capacity.ts に置く。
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
  const sheets = Array.from(root.querySelectorAll(VUE_DOM.sheet));
  const elements = Array.from(root.querySelectorAll(`[${VUE_DOM.pathAttribute}]`));
  return elements.flatMap((element, index): OverlayItem[] => {
    const path = element.getAttribute(VUE_DOM.pathAttribute) ?? '';
    const summary = describeComponent(definition, path);
    if (summary === undefined) return [];
    const sheet = element.closest(VUE_DOM.sheet);
    const rect = element.getBoundingClientRect();
    return [
      {
        key: String(index),
        path,
        summary,
        box: relativeBox(rect, rootRect, scale, 1),
        boxMm: relativeBox(rect, sheet?.getBoundingClientRect() ?? rootRect, scale, CSS_PX_PER_MM),
        pageNumber: sheet === null ? 1 : sheets.indexOf(sheet) + 1,
        ...textInfoOf(element, summary),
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

function textInfoOf(element: Element, summary: ComponentSummary): TextInfo {
  const style = summary.textStyle;
  if (!(element instanceof HTMLElement) || style === undefined) return NO_TEXT;
  const measure = characterWidthsIn(element);
  switch (summary.type) {
    case 'text':
      return textComponentInfo(element, summary, style, measure);
    case 'table': {
      const headers = Array.from(element.querySelectorAll<HTMLElement>(VUE_DOM.tableHeaderCell));
      const headerWidthsPx = headers.map((header) => innerSizeOf(header).widthPx);
      return {
        ...NO_TEXT,
        columnCapacities: flowTableCapacitiesOf(summary.columns, style, headerWidthsPx, measure),
      };
    }
    case 'fixedTable':
      return {
        ...NO_TEXT,
        columnCapacities: fixedTableCapacitiesOf(summary.columns, style, measure),
      };
    default:
      return NO_TEXT;
  }
}

function textComponentInfo(
  element: HTMLElement,
  summary: ComponentSummary,
  style: TextStyleSummary,
  measure: MeasureCharacterWidths,
): TextInfo {
  const text = element.querySelector(VUE_DOM.textContent)?.textContent ?? '';
  const cellCount = cellCountOf(summary);
  if (cellCount !== undefined) {
    return { ...NO_TEXT, text, capacity: cellsCapacityOf(cellCount) };
  }
  const box = {
    ...innerSizeOf(element),
    isOverflowChecked: element.getAttribute(VUE_DOM.checkAttribute) === VUE_DOM.overflowCheck,
  };
  return { ...NO_TEXT, text, ...textCapacitiesOf(style, box, measure) };
}

/**
 * 要素の内側の大きさ（等倍の px）。画面の拡大（transform）や回転の影響を受けないよう、
 * getBoundingClientRect ではなく計算済みのスタイルの値を使う（小数まで取れる）。
 */
function innerSizeOf(element: HTMLElement): { widthPx: number; heightPx: number } {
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
    widthPx: px(style.width) - (isBorderBox ? horizontal : 0),
    heightPx: px(style.height) - (isBorderBox ? vertical : 0),
  };
}

/** 要素に描いた書体で、全角・半角1文字の幅を測る関数。 */
function characterWidthsIn(element: HTMLElement): MeasureCharacterWidths {
  return (fontPx, isBold) =>
    measureCharacterWidths(getComputedStyle(element).fontFamily, fontPx, isBold);
}

let canvasContext: CanvasRenderingContext2D | null | undefined;

/** 書体と大きさを指定して、全角・半角1文字の幅（px）を測る。 */
function measureCharacterWidths(
  fontFamily: string,
  fontPx: number,
  isBold: boolean,
): CharacterWidths {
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
