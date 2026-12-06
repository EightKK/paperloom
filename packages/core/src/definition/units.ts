/** 1インチの長さ（mm）。pt やプリンタのドット（dpi）を mm に直すときの元。 */
export const MM_PER_INCH = 25.4;

/** pt を mm に直す係数（1pt = 1/72 インチ）。 */
export const MM_PER_PT = MM_PER_INCH / 72;

/**
 * 文字の大きさ（pt）を長さ（mm）に直す。
 *
 * @example ptToMm(72) // 25.4
 */
export function ptToMm(valuePt: number): number {
  return valuePt * MM_PER_PT;
}
