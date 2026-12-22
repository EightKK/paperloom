package dev.paperloom.pdf.svg;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 塗りと線・文字の指定の値を読む（CSS の宣言、url(#id)、太さ・文字の大きさ・破線・不透明度）。読めない値は、CSS と
 * 同じく指定がないものとして、親から引き継いだ値（引数の parent）を返す。値を当てはめるのは {@link SvgStyle}。
 */
final class SvgValues {

  /** 小文字の x の高さ。書体の値は使わず、CSS で書体の値がないときに使う 0.5em にする。 */
  private static final double EX_PER_EM = 0.5;
  private static final double BOLD_WEIGHT = 600;
  private static final double MIN_WEIGHT = 1;
  private static final double MAX_WEIGHT = 1000;

  private SvgValues() {}

  /** CSS の宣言（a: b; c: d）を読む。 */
  static Map<String, String> declarations(String text) {
    Map<String, String> result = new HashMap<>();
    if (text == null || text.isBlank()) {
      return result;
    }
    for (String declaration : text.split(";")) {
      int colon = declaration.indexOf(':');
      if (colon > 0) {
        result.put(
            declaration.substring(0, colon).trim().toLowerCase(Locale.ROOT),
            declaration.substring(colon + 1).replace("!important", "").trim());
      }
    }
    return result;
  }

  /** url(#id) の id。url でなければ null。閉じかっこがないまま値が終わる書き方は、CSS と同じく終わりで閉じたものとして読む。 */
  static String urlId(String text) {
    String trimmed = text.trim();
    if (!trimmed.startsWith("url(")) {
      return null;
    }
    int close = trimmed.indexOf(')');
    String inner = trimmed.substring(4, close < 0 ? trimmed.length() : close).trim().replace("\"", "").replace("'", "");
    return inner.startsWith("#") ? inner.substring(1) : null;
  }

  /** url(#id) の後に書いた、参照先がないときの代わりの指定。なければ空。 */
  static String urlFallback(String text) {
    int close = text.indexOf(')');
    return close < 0 ? "" : text.substring(close + 1);
  }

  /** 角のとがりの上限。1 より小さい値は SVG では誤りなので無視する。 */
  static double miterLimit(String text, double parent) {
    double value = SvgGeometry.length(text, parent);
    return value >= 1 ? value : parent;
  }

  /** 0 以上の値。負の値は読めない値として fallback。 */
  static double nonNegative(double value, double fallback) {
    return value >= 0 ? value : fallback;
  }

  /** 長さ。em と ex は文字の大きさ（fontSize）に対する割合にする。読めない値は fallback。 */
  static double fontRelativeLength(String text, double fontSize, double fallback, double percentBase) {
    String lower = text.trim().toLowerCase(Locale.ROOT);
    double ratio = lower.endsWith("em") ? 1 : lower.endsWith("ex") ? EX_PER_EM : 0;
    if (ratio == 0) {
      return SvgGeometry.length(lower, fallback, percentBase);
    }
    double value = SvgGeometry.length(lower.substring(0, lower.length() - 2), Double.NaN) * ratio * fontSize;
    return SvgGeometry.isUsable(value) ? value : fallback;
  }

  /** 文字の大きさ。百分率と em は親の大きさに対する割合。0 以下や読めない値は無視する。 */
  static double fontSize(String text, double parent) {
    String lower = text.toLowerCase(Locale.ROOT);
    double size;
    if (lower.endsWith("em")) {
      size = SvgGeometry.length(lower.substring(0, lower.length() - 2), -1) * parent;
    } else {
      size = SvgGeometry.length(lower, -1, parent);
    }
    return size > 0 && SvgGeometry.isUsable(size) ? size : parent;
  }

  /** 太さ。bold・bolder と 600 以上を太字にする。1〜1000 の外の数や読めない値は無視する（CSS の規則）。 */
  static boolean bold(String text, boolean parent) {
    switch (text.toLowerCase(Locale.ROOT)) {
      case "bold", "bolder" -> {
        return true;
      }
      case "normal", "lighter" -> {
        return false;
      }
      default -> {
        if (!SvgGeometry.NUMBER.matcher(text).matches()) {
          return parent;
        }
        double weight = Double.parseDouble(text);
        return weight >= MIN_WEIGHT && weight <= MAX_WEIGHT ? weight >= BOLD_WEIGHT : parent;
      }
    }
  }

  /**
   * 破線の並び。負の値があれば読めない値として無視し、すべて 0 なら実線にする（SVG の規則。
   * PDF ではすべて 0 の並びは誤りになる）。
   */
  static double[] dashArray(String text, double[] parent) {
    if (text.equals("none")) {
      return new double[0];
    }
    double[] values = SvgGeometry.allNumbers(text);
    if (values == null) {
      return parent;
    }
    double total = 0;
    for (double value : values) {
      if (value < 0) {
        return parent;
      }
      total += value;
    }
    return total > 0 && SvgGeometry.isUsable(total) ? values : new double[0];
  }

  /** 不透明度（0〜1。百分率も読む）。読めない値は 1。 */
  static double unit(String text) {
    double value = text.endsWith("%") ? SvgGeometry.length(text.substring(0, text.length() - 1), 100) / 100 : SvgGeometry.length(text, 1);
    return Math.max(0, Math.min(1, value));
  }
}
