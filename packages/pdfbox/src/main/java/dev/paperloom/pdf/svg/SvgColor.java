package dev.paperloom.pdf.svg;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * SVG の色（#rgb・#rgba・#rrggbb・#rrggbbaa・rgb()・rgba()・hsl()・hsla()・CSS の色の名前）。値は 0〜1 の RGB と
 * 不透明度（alpha）。不透明度は、描くときに塗りや線の不透明度に掛ける。
 *
 * <p>色の名前は {@link SvgColorNames}、rgb()・hsl() の関数は {@link SvgColorFunctions} が読む。
 *
 * <p>読めない色は null を返し、呼ぶ側は「指定がない」ものとして扱う（CSS と同じく、誤った宣言は無視する）。
 * 例外にすると、色の書き誤り1つで SVG 全体が描けなくなる。
 */
record SvgColor(float red, float green, float blue, float alpha) {

  static final SvgColor BLACK = new SvgColor(0, 0, 0, 1);

  private static final Pattern HEX = Pattern.compile("[0-9a-f]+");

  /** 塗らない指定（none・transparent）か。読めない色とは区別する（読めない色は指定がないものとして扱う）。 */
  static boolean isNone(String value) {
    String text = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    return text.equals("none") || text.equals("transparent");
  }

  /**
   * 色を読む。none・transparent・読めない値は null。
   *
   * @param current currentColor が指す色（null なら黒）
   */
  static SvgColor parse(String value, SvgColor current) {
    if (value == null) {
      return null;
    }
    String text = value.trim().toLowerCase(Locale.ROOT);
    if (text.isEmpty() || isNone(text)) {
      return null;
    }
    if (text.equals("currentcolor")) {
      return current == null ? BLACK : current;
    }
    SvgColor named = SvgColorNames.get(text);
    if (named != null) {
      return named;
    }
    if (text.startsWith("#")) {
      return hex(text.substring(1));
    }
    int open = text.indexOf('(');
    if (open < 0) {
      return null;
    }
    // 閉じかっこがないまま値が終わる書き方は、CSS では値の終わりで閉じたものとして読む。
    String inside = text.endsWith(")") ? text.substring(open + 1, text.length() - 1) : text.substring(open + 1);
    return switch (text.substring(0, open).trim()) {
      case "rgb", "rgba" -> SvgColorFunctions.rgb(inside);
      case "hsl", "hsla" -> SvgColorFunctions.hsl(inside);
      default -> null;
    };
  }

  /** 16進の色（3・4・6・8 桁）。4 桁と 8 桁の最後は不透明度。 */
  static SvgColor hex(String digits) {
    if (!HEX.matcher(digits).matches()) {
      return null;
    }
    String full =
        switch (digits.length()) {
          case 3, 4 -> {
            StringBuilder doubled = new StringBuilder();
            for (char digit : digits.toCharArray()) {
              doubled.append(digit).append(digit);
            }
            yield doubled.toString();
          }
          case 6, 8 -> digits;
          default -> null;
        };
    if (full == null) {
      return null;
    }
    float alpha = full.length() == 8 ? Integer.parseInt(full.substring(6, 8), 16) / 255f : 1;
    return new SvgColor(
        Integer.parseInt(full.substring(0, 2), 16) / 255f,
        Integer.parseInt(full.substring(2, 4), 16) / 255f,
        Integer.parseInt(full.substring(4, 6), 16) / 255f,
        alpha);
  }
}
