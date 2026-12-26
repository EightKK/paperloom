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
