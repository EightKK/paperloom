package dev.paperloom.pdf.barcode;

import java.util.ArrayList;
import java.util.List;

/**
 * GS1 のアプリケーション識別子（AI）で書いた値を読む。書き方は (01)04912345678904(17)261231 のように、
 * AI を括弧で囲み、その後にデータを続ける。
 *
 * <p>受け付ける値は、ブラウザの描画（bwip-js が使う BWIPP の gs1process）とそろえる。読み方も BWIPP と同じで、
 * AI は ( から ) まで、データはその後から次の ( の前まで（データの中の ) はデータの文字として扱う）。
 * 読んだ値は {@link Gs1Lint} が、BWIPP と同じ AI の規則の表（gs1-syntax.json）で確かめる。
 */
final class Gs1 {

  /**
   * 1つの AI とデータ。
   *
   * @param fixedLength データの長さが決まっている AI か（区切りの FNC1 が要らない）
   */
  record Element(String ai, String data, boolean fixedLength) {}

  private Gs1() {}

  /** GS1-128 の値を読む。BWIPP の gs1-128 と同じく、必要な AI（表の req）がそろっているかは確かめない。 */
  static List<Element> parse(String value) {
    return parse(value, false);
  }

  /** GS1 DataMatrix の値を読む。BWIPP の gs1datamatrix と同じく、必要な AI がそろっているかも確かめる。 */
  static List<Element> parseCheckingRequisites(String value) {
    return parse(value, true);
  }

  /** GS1 のモジュラス10。数字の並びに付けるチェックディジット。右端から奇数番目に3を掛ける。 */
  static int checkDigit(String digits) {
    int sum = 0;
    for (int index = 0; index < digits.length(); index++) {
      int digit = digits.charAt(digits.length() - 1 - index) - '0';
      sum += index % 2 == 0 ? digit * 3 : digit;
    }
    return (10 - sum % 10) % 10;
  }

  /**
   * BWIPP と同じく、最後の ( の後に何もなければ読み飛ばす。( だけの値は AI のない値として受け付ける
   * （BWIPP がそうするので、ブラウザと結果をそろえる）。
   */
  private static List<Element> parse(String value, boolean checkRequisites) {
    if (!value.startsWith("(")) {
      throw new BarcodeException("GS1 の値は (01)04912345678904(17)261231 のように、AI を括弧で囲んで書いてください");
    }
    Gs1Syntax syntax = Gs1Syntax.get();
    List<Element> elements = new ArrayList<>();
    String rest = value.substring(1);
    while (!rest.isEmpty()) {
      int close = rest.indexOf(')');
      if (close < 0) {
        throw new BarcodeException("AI「(" + rest + "」を ) で閉じてください");
      }
      String ai = rest.substring(0, close);
      String afterAi = rest.substring(close + 1);
      int open = afterAi.indexOf('(');
      elements.add(new Element(ai, open < 0 ? afterAi : afterAi.substring(0, open), syntax.isFixedLength(ai)));
      rest = open < 0 ? "" : afterAi.substring(open + 1);
    }
    Gs1Lint.check(elements, checkRequisites, syntax);
    return elements;
  }
}
