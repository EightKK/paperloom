/**
 * 寸法（mm）を比べるときの誤差の扱い。はみ出しの検証で同じ値を使う。
 */

/** 小数の計算誤差を許す幅（mm）。0.01mm は印刷で見分けられない。 */
export const TOLERANCE_MM = 0.01;

/** メッセージに書く寸法。小数の計算誤差（30.4 - 3.3 * 2 が 23.799999999999997 になるなど）を 0.01mm 単位に丸める。 */
export function roundMm(valueMm: number): number {
  return Math.round(valueMm * 100) / 100;
}
