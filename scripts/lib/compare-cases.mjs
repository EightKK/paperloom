// compare-renderers が比べる帳票の選び方と、一致の決め方。

/**
 * 代表帳票の id。全件より短い時間で、描き方の違う帳票をひととおり確かめるときに使う（--representative）。
 * ラベル（single）・頁計と繰越（fixedRows）・流し込み（flow）・ラベル用紙（labelSheet）・複写（copies）・
 * 派生定義（extends）から1つずつ選ぶ。
 */
export const REPRESENTATIVE_FORM_IDS = [
  'itemLabel',
  'salesLedger',
  'deliveryNote',
  'addressLabels',
  'deliverySet',
  'inspectionCertificateEn',
];

/**
 * 1つの組を一致とみなすか。ページ数が同じで、すべてのページを比べていて、どのページの違いも上限以下のとき。
 * 比べたページが足りないとき（1ページも画像にならなかったときなど）は、違いが0でも一致にしない。
 *
 * @param {{ chromePages: number, javaPages: number, differences: readonly number[] }} compared ページ数と、ページごとの違う画素の割合（%）
 * @param {number} threshold 違う画素の割合の上限（%）
 * @returns {boolean} 一致したか
 * @example isMatched({ chromePages: 1, javaPages: 1, differences: [0.3] }, 1) // true
 */
export function isMatched({ chromePages, javaPages, differences }, threshold) {
  return (
    chromePages > 0 &&
    chromePages === javaPages &&
    differences.length === chromePages &&
    differences.every((percent) => percent <= threshold)
  );
}
