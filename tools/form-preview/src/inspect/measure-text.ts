import type { ComponentSummary } from './describe-component.js';
import {
  cellCountOf,
  cellsCapacityOf,
  fixedTableCapacitiesOf,
  flowTableCapacitiesOf,
  textCapacitiesOf,
  type CharacterWidths,
  type MeasureCharacterWidths,
} from './component-capacity.js';
import type { OverlayItem } from './measure-sheet.js';
import type { TextStyleSummary } from './text-style-summary.js';
import { VUE_DOM } from './vue-dom.js';

/**
 * 描画した部品の要素から、描いた文字と、枠の内側の大きさを読む。測った値から入る文字数を決める決まりは
 * component-capacity.ts に置く。
 */

/** 全角・半角の幅を測るときの見本の文字。半角は帳票に多い数字で測る。 */
const FULL_WIDTH_SAMPLE = 'あ';
const HALF_WIDTH_SAMPLE = '0';

export type TextInfo = Pick<
  OverlayItem,
  'text' | 'capacity' | 'shrinkCapacity' | 'columnCapacities'
>;

export const NO_TEXT: TextInfo = {
  text: undefined,
  capacity: undefined,
  shrinkCapacity: undefined,
  columnCapacities: [],
};

/** 部品に描いた文字と、入る文字数の目安。 */
export function textInfoOf(element: Element, summary: ComponentSummary): TextInfo {
  const style = summary.textStyle;
  if (!(element instanceof HTMLElement) || style === undefined) return NO_TEXT;
  const measure = characterWidthsIn(element);
  switch (summary.type) {
    case 'text':
      return textComponentInfo(element, summary, style, measure);
    case 'table': {
      // まとめの見出しがある表では、列の見出しが違う段に分かれるので、列の番号で1つずつ探す。
      const headerWidthsPx = summary.columns.map((_, index) => {
        const key = `${VUE_DOM.columnHeaderKey}${index}`;
        const selector = `[${VUE_DOM.cellAttribute}="${key}"]`;
        const header = element.querySelector<HTMLElement>(selector);
        return header === null ? 0 : innerSizeOf(header).widthPx;
      });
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
