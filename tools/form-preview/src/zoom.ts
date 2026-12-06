/**
 * 帳票を並べる拡大率。画面に依存しないのでテストできる。
 */

/** 拡大の操作（range）で選べる範囲と刻み。 */
export const ZOOM_RANGE = { min: 0.25, max: 1.5, step: 0.05 } as const;

/** はじめの拡大率。 */
export const DEFAULT_ZOOM = 0.6;

/**
 * 保存しておいた拡大率を読む。読めないか、拡大の操作で選べる範囲の外なら、はじめの拡大率にする。
 *
 * @example parseSavedZoom('0.8') // 0.8
 */
export function parseSavedZoom(text: string | null): number {
  const value = Number(text);
  const isInRange = value >= ZOOM_RANGE.min && value <= ZOOM_RANGE.max;
  return text !== null && isInRange ? value : DEFAULT_ZOOM;
}
