package dev.paperloom.pdf.json;

import java.util.HexFormat;

/** JSON の文字列の書き方。問題の文に印字データの値を書くとき、core（JSON.stringify）と同じ文字にする。 */
public final class JsonText {

  private JsonText() {}

  /** 文字列を二重引用符で囲み、「"」・「\」・制御文字・対になっていないサロゲートをエスケープする。 */
  public static String quote(String text) {
    StringBuilder quoted = new StringBuilder("\"");
    text.codePoints().forEach(codePoint -> quoted.append(escaped(codePoint)));
    return quoted.append('"').toString();
  }

  private static String escaped(int codePoint) {
    return switch (codePoint) {
      case '"' -> "\\\"";
      case '\\' -> "\\\\";
      case '\b' -> "\\b";
      case '\f' -> "\\f";
      case '\n' -> "\\n";
      case '\r' -> "\\r";
      case '\t' -> "\\t";
      default -> {
        boolean isLoneSurrogate = codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE;
        yield codePoint < 0x20 || isLoneSurrogate
            ? "\\u" + HexFormat.of().toHexDigits((char) codePoint)
            : Character.toString(codePoint);
      }
    };
  }
}
