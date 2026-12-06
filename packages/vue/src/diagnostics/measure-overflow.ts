/**
 * 文字が枠からはみ出しているかを、画面上の大きさで確かめる。
 * container は大きさの決まった枠、content はその中の文字の要素。
 */

/** 計測の丸め誤差として許す幅（px）。 */
export const TOLERANCE_PX = 1;

export function isOverflowing(container: HTMLElement, content: HTMLElement): boolean {
  const available = innerSizeOf(container);
  // 横書きでは行の長さが scrollWidth、行の並びが offsetHeight に表れる。
  // 縦書きでは向きが入れ替わり、行の長さが scrollHeight、行の並びが offsetWidth に表れる。
  const width = Math.max(content.scrollWidth, content.offsetWidth);
  const height = Math.max(content.scrollHeight, content.offsetHeight);
  return width > available.width + TOLERANCE_PX || height > available.height + TOLERANCE_PX;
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
