/**
 * 文字が枠からはみ出しているかを、画面上の大きさで確かめる。
 * container は大きさの決まった枠、content はその中の文字の要素。
 */

/** 計測の丸め誤差として許す幅（px）。 */
export const TOLERANCE_PX = 1;

export function isOverflowing(container: HTMLElement, content: HTMLElement): boolean {
  const { widthPx, heightPx } = textExcessOf(container, content);
  return widthPx > TOLERANCE_PX || heightPx > TOLERANCE_PX;
}

/**
 * 1行のまま縮める文字（shrink）の、行の長さの許容（px）。はみ出しの診断と同じ 1px を許すと、最後の文字の端が枠で
 * 切れる。計算の誤差の分だけを許す（Java の TextFitter と同じ値）。
 */
const LINE_TOLERANCE_PX = 0.05;

/** 縮める文字が枠に収まっているか。折り返さない文字は、行の長さを px に丸めずに比べる。 */
export function fitsInBox(container: HTMLElement, content: HTMLElement): boolean {
  const { widthPx, heightPx } = textExcessOf(container, content);
  const style = getComputedStyle(content);
  if (style.whiteSpace !== 'pre') return widthPx <= TOLERANCE_PX && heightPx <= TOLERANCE_PX;
  const isVertical = style.writingMode.startsWith('vertical');
  const [linePx, acrossPx] = isVertical ? [heightPx, widthPx] : [widthPx, heightPx];
  const exactPx = lineExcessOf(container, content, isVertical ? 'height' : 'width') ?? linePx;
  return exactPx <= LINE_TOLERANCE_PX && acrossPx <= TOLERANCE_PX;
}

/**
 * 行の長さが枠からはみ出した長さ（px）。scrollWidth などは整数に丸められ、枠の端で切れる 1px 未満の長さが
 * 分からないので、要素を文字の長さに広げて、丸められていない大きさを読む。表示していない要素では測れず undefined。
 */
function lineExcessOf(
  container: HTMLElement,
  content: HTMLElement,
  side: 'width' | 'height',
): number | undefined {
  const box = getComputedStyle(container);
  const px = (value: string) => (value.endsWith('px') ? Number.parseFloat(value) : Number.NaN);
  const paddings =
    side === 'width' ? [box.paddingLeft, box.paddingRight] : [box.paddingTop, box.paddingBottom];
  const available = paddings.reduce((rest, value) => rest - (px(value) || 0), px(box[side]));
  const original = content.style[side];
  content.style[side] = 'max-content';
  const length = px(getComputedStyle(content)[side]);
  content.style[side] = original;
  const excess = length - available;
  return Number.isNaN(excess) ? undefined : excess;
}

/** 文字が枠からはみ出した長さ（px）。収まっていれば 0 以下。 */
export function textExcessOf(
  container: HTMLElement,
  content: HTMLElement,
): { widthPx: number; heightPx: number } {
  const available = innerSizeOf(container);
  // 横書きでは行の長さが scrollWidth、行の並びが offsetHeight に表れる。
  // 縦書きでは向きが入れ替わり、行の長さが scrollHeight、行の並びが offsetWidth に表れる。
  return {
    widthPx: Math.max(content.scrollWidth, content.offsetWidth) - available.width,
    heightPx: Math.max(content.scrollHeight, content.offsetHeight) - available.height,
  };
}

/**
 * 枠の中で文字に使える大きさ（px）。clientWidth・clientHeight は内側の余白（padding）を含むので、
 * 表のセルのように余白のある枠では、余白を除いて比べる。余白に入った文字は切れて見えるため。
 */
function innerSizeOf(container: HTMLElement): { width: number; height: number } {
  const style = container.ownerDocument.defaultView?.getComputedStyle(container);
  const px = (value: string | undefined) => Number.parseFloat(value ?? '') || 0;
  return {
    width: container.clientWidth - px(style?.paddingLeft) - px(style?.paddingRight),
    height: container.clientHeight - px(style?.paddingTop) - px(style?.paddingBottom),
  };
}
