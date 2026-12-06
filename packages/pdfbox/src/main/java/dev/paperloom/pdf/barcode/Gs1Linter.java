package dev.paperloom.pdf.barcode;

import java.util.Optional;

/**
 * GS1 の AI のデータの1つの部分を確かめる検査。BWIPP の gs1process の lint〜 にあたる。
 * どの部分にどの検査を使うかは、AI の規則の表（gs1-syntax.json）で決まる。
 */
@FunctionalInterface
interface Gs1Linter {

  /**
   * @param value データの1つの部分（空ではない）
   * @return 問題の説明。問題がなければ空
   */
  Optional<String> check(String value);

  /** 問題がないときの結果。 */
  static Optional<String> ok() {
    return Optional.empty();
  }

  /** 問題があるときの結果。 */
  static Optional<String> problem(String message) {
    return Optional.of(message);
  }
}
