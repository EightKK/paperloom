// 同じ環境・同じ描き方で作った2つの PDF を、許容値なしで比べる。ページ数・用紙の大きさ・見た目を別々に判定する。
import {
  cropImage,
  encodePng,
  findColorDifferences,
  markDifferences,
} from '../../packages/cli/src/lib/color-image.mjs';
import { toAreaMm } from '../../packages/cli/src/lib/diff-areas.mjs';
import {
  isSamePageSize,
  pdfPageSizes,
  renderColorPage,
} from '../../packages/cli/src/lib/page-diff.mjs';

/** @typedef {import('../../packages/cli/src/lib/color-image.mjs').ColorImage} ColorImage */
/** @typedef {import('../../packages/cli/src/lib/diff-areas.mjs').PixelArea} PixelArea */
/** @typedef {import('../../packages/cli/src/lib/page-diff.mjs').PageSize} PageSize */

/**
 * 違いの種類。
 * - pageAdded・pageRemoved：変更後だけ・変更前だけにあるページ
 * - pageSize：用紙の大きさが違う（見た目は比べない）
 * - image：見た目が違う
 *
 * @typedef {'pageAdded' | 'pageRemoved' | 'pageSize' | 'image'} DifferenceKind
 */

/**
 * @typedef {object} PageDifference 違うページ
 * @property {number} page 何ページ目か（1 から）
 * @property {DifferenceKind} kind 違いの種類
 * @property {PageSize} [before] 変更前の用紙の大きさ（変更前にあるページだけ）
 * @property {PageSize} [after] 変更後の用紙の大きさ（変更後にあるページだけ）
 * @property {import('../../packages/cli/src/lib/diff-areas.mjs').AreaMm[]} [areas] 見た目の違うところ
 */

/** 切り抜きの周りに残す余白（mm）。何の項目かが分かるように、隣の見出しまで入る幅にする。 */
const CROP_MARGIN_MM = 5;
/** 切り抜きを作る数の、1ページごとの上限。全面が違うときに画像が増えすぎないようにする。結果には全部の場所を残す。 */
const MAX_CROPS = 10;
const MM_PER_INCH = 25.4;

/**
 * ページごとに比べる。画像は1ページずつ読み、比べ終えたら手放す（高い解像度の全ページを同時に持たないため）。
 *
 * @param {string} beforePdf 変更前の PDF
 * @param {string} afterPdf 変更後の PDF
 * @param {number} dpi 比べる解像度
 * @param {(name: string, png: Buffer) => Promise<void>} saveImage 違うところを見せる画像を保存する関数
 * @returns {Promise<PageDifference[]>} 違うページ。すべて同じなら空
 * @example await compareExactly('before.pdf', 'after.pdf', 150, async () => {}) // []
 */
export async function compareExactly(beforePdf, afterPdf, dpi, saveImage) {
  const beforeSizes = pdfPageSizes(beforePdf);
  const afterSizes = pdfPageSizes(afterPdf);
  /** @type {PageDifference[]} */
  const differences = [];
  for (let index = 0; index < Math.max(beforeSizes.length, afterSizes.length); index += 1) {
    const page = index + 1;
    const structural = compareStructure(page, beforeSizes[index], afterSizes[index]);
    if (structural !== undefined) {
      differences.push(structural);
      continue;
    }
    const before = renderColorPage(beforePdf, page, dpi);
    const after = renderColorPage(afterPdf, page, dpi);
    const areas = findColorDifferences(before, after, dpi);
    if (areas.length === 0) continue;
    differences.push({ page, kind: 'image', areas: areas.map((area) => toAreaMm(area, dpi)) });
    await saveImages(`page-${page}`, before, after, areas, dpi, saveImage);
  }
  return differences;
}

/**
 * 画像にする前に分かる違い（片方にしかないページ・用紙の大きさ）。
 *
 * @param {number} page 何ページ目か
 * @param {PageSize | undefined} before 変更前の用紙の大きさ（ページがなければ undefined）
 * @param {PageSize | undefined} after 変更後の用紙の大きさ（ページがなければ undefined）
 * @returns {PageDifference | undefined} 違い。なければ undefined
 * @example compareStructure(2, { widthMm: 210, heightMm: 297 }, undefined)?.kind // 'pageRemoved'
 */
export function compareStructure(page, before, after) {
  if (before === undefined) return { page, kind: 'pageAdded', after };
  if (after === undefined) return { page, kind: 'pageRemoved', before };
  return isSamePageSize(before, after, 0) ? undefined : { page, kind: 'pageSize', before, after };
}

/**
 * @param {string} name 画像の名前の先頭（page-1 など）
 * @param {ColorImage} before 変更前
 * @param {ColorImage} after 変更後
 * @param {readonly PixelArea[]} areas 違うところ
 * @param {number} dpi 画像の解像度
 * @param {(name: string, png: Buffer) => Promise<void>} saveImage 保存する関数
 */
async function saveImages(name, before, after, areas, dpi, saveImage) {
  await saveImage(`${name}-diff.png`, encodePng(markDifferences(before, after)));
  const margin = Math.round((CROP_MARGIN_MM * dpi) / MM_PER_INCH);
  for (const [index, area] of areas.slice(0, MAX_CROPS).entries()) {
    const prefix = `${name}-area-${index + 1}`;
    await saveImage(`${prefix}-before.png`, encodePng(cropImage(before, area, margin)));
    await saveImage(`${prefix}-after.png`, encodePng(cropImage(after, area, margin)));
  }
}
