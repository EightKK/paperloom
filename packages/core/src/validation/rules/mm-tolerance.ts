/**
 * 寸法（mm）を比べるときの誤差の扱い。はみ出しの検証で同じ値を使う。
 */

/** 小数の計算誤差を許す幅（mm）。0.01mm は印刷で見分けられない。 */
export const TOLERANCE_MM = 0.01;

/**
 * ラベル用紙の面の並び（送りとラベルの大きさ、並び全体と描ける領域）を比べるときに許す幅（mm）。
 * 並びは帳票定義に書いた寸法を足し合わせて比べるだけなので、小数の足し算の誤差だけを許し、
 * 部品のはみ出し（TOLERANCE_MM）より狭くする。Java（MmTolerance.LABEL_GRID_TOLERANCE_MM）と同じ値。
 */
export const LABEL_GRID_TOLERANCE_MM = 0.001;

/** メッセージに書く寸法。小数の計算誤差（30.4 - 3.3 * 2 が 23.799999999999997 になるなど）を 0.01mm 単位に丸める。 */
export function roundMm(valueMm: number): number {
  return Math.round(valueMm * 100) / 100;
}
