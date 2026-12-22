package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.values.ScalarValues;

/**
 * 寸法（mm）を比べるときの誤差の扱い。core の validation/rules/mm-tolerance.ts と同じ値。
 */
final class MmTolerance {

  /**
   * 部品と body のはみ出しで許す小数の計算誤差（mm）。余白を引いた領域などは計算の誤差を含む
   * （30.4 - 3.3 * 2 は 23.799999999999997）。0.01mm は印刷で見分けられない。
   */
  static final double TOLERANCE_MM = 0.01;

  /**
   * ラベル用紙の面の並び（送りとラベルの大きさ、並び全体と描ける領域）を比べるときに許す幅（mm）。
   * 並びは帳票定義に書いた寸法を足し合わせて比べるだけなので、小数の足し算の誤差だけを許し、
   * 部品のはみ出し（TOLERANCE_MM）より狭くする。
   */
  static final double LABEL_GRID_TOLERANCE_MM = 0.001;

  private MmTolerance() {}

  /**
   * メッセージに書く寸法。小数第2位までにする（core の roundMm と同じ。余計な 0 を付けない）。小数の計算誤差
   * （30.4 - 3.3 * 2 が 23.799999999999997 になるなど）をメッセージに出さない。
   */
  static String round(double valueMm) {
    return ScalarValues.toJsString(Math.round(valueMm * 100) / 100.0);
  }
}
