// 承認済みのページ画像と今のページ画像を、変えてよい部品の範囲を除いて、1画素も違わないかで比べる。
// 描画の記録に出ない違い（色・線・塗り、許していない部品の描き方）を見つけるため。
import { findColorDifferences } from './color-image.mjs';

/** @typedef {import('./color-image.mjs').ColorImage} ColorImage */
/** @typedef {import('@paperloom/testing').PageRegion} PageRegion */

/**
 * 変えてよい範囲の周りに足す幅（mm）。文字の縁や線の太さは枠から少し出るため。隣の部品まで隠さない大きさにする。
 */
const MARGIN_MM = 0.3;
const MM_PER_INCH = 25.4;

/**
 * 変えてよい範囲を除いて比べる。
 *
 * @param {ColorImage} before 承認済みの画像
 * @param {ColorImage} after 今の画像（同じ大きさ）
 * @param {number} dpi 画像の解像度
 * @param {{ allowed: readonly PageRegion[], protectedRegions: readonly PageRegion[] }} regions このページの範囲。
 *   保護した部品の範囲は、変えてよい範囲と重なっていても比べる
 * @returns {import('./diff-areas.mjs').PixelArea[]} 違うところ。なければ空
 * @throws {Error} 大きさが違うとき（呼び出し側で先に確かめる）
 * @example findUnexpectedDifferences(before, after, 150, { allowed: [], protectedRegions: [] })
 */
export function findUnexpectedDifferences(before, after, dpi, { allowed, protectedRegions }) {
  if (allowed.length === 0) return findColorDifferences(before, after, dpi);
  const masked = { ...after, pixels: Uint8Array.from(after.pixels) };
  for (const region of allowed) copyRegion(before, masked, pixelsOf(region, dpi, MARGIN_MM));
  // 隠した範囲のうち、保護した部品のところは、今の画像に戻す。
  for (const region of protectedRegions) copyRegion(after, masked, pixelsOf(region, dpi, 0));
  return findColorDifferences(before, masked, dpi);
}

/**
 * @param {PageRegion} region 用紙の上の範囲
 * @param {number} dpi 画像の解像度
 * @param {number} marginMm 周りに足す幅
 * @returns {{ left: number, top: number, right: number, bottom: number }} 画素の範囲（right・bottom は含まない）
 */
function pixelsOf({ boundsMm: { x, y, width, height } }, dpi, marginMm) {
  const pixels = (/** @type {number} */ mm) => (mm * dpi) / MM_PER_INCH;
  return {
    left: Math.floor(pixels(x - marginMm)),
    top: Math.floor(pixels(y - marginMm)),
    right: Math.ceil(pixels(x + width + marginMm)),
    bottom: Math.ceil(pixels(y + height + marginMm)),
  };
}

/**
 * @param {ColorImage} from 写す元
 * @param {ColorImage} to 写す先（同じ大きさ）
 * @param {{ left: number, top: number, right: number, bottom: number }} area 画素の範囲。画像の外は切り詰める
 */
function copyRegion(from, to, { left, top, right, bottom }) {
  const [start, end] = [Math.max(0, left), Math.min(from.width, right)];
  if (start >= end) return;
  for (let row = Math.max(0, top); row < Math.min(from.height, bottom); row += 1) {
    const offset = row * from.width * 3;
    to.pixels.set(from.pixels.subarray(offset + start * 3, offset + end * 3), offset + start * 3);
  }
}
