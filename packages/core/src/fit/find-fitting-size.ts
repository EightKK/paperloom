/**
 * 文字を枠に収めるための、最大の文字の大きさを探す。
 * 実際に収まるかどうかの判定（画面での計測）は呼び出し側が fits で渡す。
 * こうすることで、探索の手順を画面なしでテストできる。
 */

export interface FitSearch {
  /** 最初に試す大きさ（pt）。収まればこの値を返す。 */
  readonly maxPt: number;
  /** これより小さくしない下限（pt）。maxPt より大きければ maxPt を下限にする（縮めるだけで、大きくはしない）。 */
  readonly minPt: number;
  /** 大きさを変える刻み（pt）。 */
  readonly stepPt: number;
  /** その大きさで枠に収まるかどうか。 */
  readonly fits: (sizePt: number) => boolean;
}

export interface FitResult {
  readonly sizePt: number;
  /** 下限まで小さくしても収まらなかったときは false。 */
  readonly fits: boolean;
}

/**
 * 二分探索で、収まる最大の大きさを stepPt 刻みで求める。結果は minPt と maxPt の小さいほう以上、maxPt 以下。
 *
 * @example findFittingSize({ maxPt: 10, minPt: 5, stepPt: 0.25, fits: (pt) => pt <= 7.6 }) // { sizePt: 7.5, fits: true }
 */
export function findFittingSize(search: FitSearch): FitResult {
  const { maxPt, stepPt, fits } = search;
  // 下限が文字の大きさより大きい定義（fontPt 4.5 で minFontPt を省いた 5 など）でも、縮めた結果が元の文字より
  // 大きくならないようにする。
  const minPt = Math.min(search.minPt, maxPt);
  if (fits(maxPt)) {
    return { sizePt: maxPt, fits: true };
  }
  if (!fits(minPt)) {
    return { sizePt: minPt, fits: false };
  }
  // 刻みの数で探索し、小数の誤差が積み重ならないようにする。
  let low = 0; // 収まることが分かっている刻み（minPt からの数）
  // 収まらないことが分かっている刻み。maxPt - minPt が刻みの倍数でないときは切り上げる。切り捨てると、まだ試していない
  // 最後の刻み（maxPt のすぐ下）を収まらないものとして扱い、1段小さい大きさを返してしまう。
  let high = Math.ceil((maxPt - minPt) / stepPt);
  while (high - low > 1) {
    const middle = Math.floor((low + high) / 2);
    if (fits(minPt + middle * stepPt)) {
      low = middle;
    } else {
      high = middle;
    }
  }
  return { sizePt: minPt + low * stepPt, fits: true };
}
