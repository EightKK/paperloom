import type { TraceBounds, TraceOverflow } from '@paperloom/core';
import { MM_PER_PX } from '../layout/css-units.js';
import { textExcessOf, TOLERANCE_PX } from './measure-overflow.js';
import { scaleOf } from './page-overflow.js';

/** 1px あたりの pt（CSS の 96dpi）。 */
const PT_PER_PX = 72 / 96;
/** 記録する長さと文字の大きさの細かさ。計測の丸めより細かい桁を書くと、同じ帳票の記録が実行ごとに変わる。 */
const MM_DIGITS = 3;
const PT_DIGITS = 2;

/** 描いた要素の大きさを、用紙の上の mm・pt で読む。測れないときは、0 と区別できるよう null を返す。 */
export interface TraceMeasure {
  boundsOf(element: Element, insetMm?: number): TraceBounds | null;
  fontPtOf(element: Element): number | null;
  textOverflowOf(container: HTMLElement, content: HTMLElement): TraceOverflow | null;
  rowOverflowOf(row: HTMLElement): TraceOverflow | null;
}

/**
 * 1枚の用紙の要素を測る関数を作る。
 *
 * @param sheet 用紙の要素（.pl-sheet）。位置はこの左上から測る
 * @param isPaged ページの大きさが決まる帳票か。flow の帳票は改ページの位置が分からないので、位置を測れない
 */
export function createTraceMeasure(sheet: HTMLElement, isPaged: boolean): TraceMeasure {
  const sheetRect = sheet.getBoundingClientRect();
  // 大きさを持たない環境（happy-dom など）と、隠れている帳票では測れない。
  const isMeasurable = sheet.offsetWidth > 0 && sheetRect.width > 0;
  const mmPerPx = MM_PER_PX / scaleOf(sheet, sheetRect);
  return {
    boundsOf(element, insetMm = 0) {
      if (!isMeasurable || !isPaged) return null;
      const rect = element.getBoundingClientRect();
      const lengthOf = (px: number) => roundMm(Math.max(px * mmPerPx - insetMm * 2, 0));
      return {
        x: roundMm((rect.left - sheetRect.left) * mmPerPx + insetMm),
        y: roundMm((rect.top - sheetRect.top) * mmPerPx + insetMm),
        width: lengthOf(rect.width),
        height: lengthOf(rect.height),
      };
    },
    fontPtOf(element) {
      const size = element.ownerDocument.defaultView?.getComputedStyle(element).fontSize;
      const px = Number.parseFloat(size ?? '');
      return isMeasurable && Number.isFinite(px) ? round(px * PT_PER_PX, PT_DIGITS) : null;
    },
    textOverflowOf(container, content) {
      if (!isMeasurable) return null;
      const { widthPx, heightPx } = textExcessOf(container, content);
      return { width: excessMm(widthPx), height: excessMm(heightPx) };
    },
    rowOverflowOf(row) {
      return isMeasurable ? { width: excessMm(row.scrollWidth - row.clientWidth) } : null;
    },
  };
}

/** はみ出した長さ。計測の丸めの範囲は、診断（collect-diagnostics.ts）と同じく収まっているとみなす。 */
function excessMm(px: number): number {
  return px > TOLERANCE_PX ? roundMm(px * MM_PER_PX) : 0;
}

function roundMm(value: number): number {
  return round(value, MM_DIGITS);
}

function round(value: number, digits: number): number {
  // -0 は JSON では 0 になるが、比べると 0 と違うものになるので、0 にそろえる。
  return Number(value.toFixed(digits)) + 0;
}
