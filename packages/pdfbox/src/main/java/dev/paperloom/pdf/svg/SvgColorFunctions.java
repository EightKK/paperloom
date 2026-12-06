package dev.paperloom.pdf.svg;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** 色の関数（rgb()・rgba()・hsl()・hsla()）を読む。CSS Color Module Level 4 の書き方と、古いカンマ区切りの書き方。 */
final class SvgColorFunctions {

  private static final Pattern NUMBER = Pattern.compile("[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?");
  private static final double FULL_TURN_DEG = 360;
  private static final double CHANNEL_MAX = 255;

  private SvgColorFunctions() {}

  /**
   * 関数の引数。カンマ区切り（rgb(255, 0, 0, 0.5)）と、空白区切りで不透明度を / の後に書く形（rgb(255 0 0 / 50%)）。
   * 形が合わなければ null。
   */
  private record Arguments(List<String> channels, String alpha, boolean commas) {}

  private static Arguments arguments(String inside) {
    String text = inside.trim();
    if (text.contains(",")) {
      List<String> parts = new ArrayList<>();
      for (String part : text.split(",", -1)) {
        parts.add(part.trim());
      }
      if (parts.size() < 3 || parts.size() > 4 || parts.stream().anyMatch(String::isEmpty) || text.contains("/")) {
        return null;
      }
      return new Arguments(parts.subList(0, 3), parts.size() == 4 ? parts.get(3) : null, true);
    }
    String[] slash = text.split("/", -1);
    if (slash.length > 2) {
      return null;
    }
    String[] channels = slash[0].trim().split("\\s+");
    String alpha = slash.length == 2 ? slash[1].trim() : null;
    if (channels.length != 3 || (alpha != null && (alpha.isEmpty() || alpha.contains(" ")))) {
      return null;
    }
    return new Arguments(List.of(channels), alpha, false);
  }

  /** rgb()・rgba() のかっこの中。読めなければ null。 */
  static SvgColor rgb(String inside) {
    Arguments arguments = arguments(inside);
    if (arguments == null) {
      return null;
    }
    List<String> channels = arguments.channels();
    // カンマ区切りの古い書き方では、3つの値をすべて数か、すべて百分率で書く（CSS の規則）。
    long percents = channels.stream().filter(channel -> channel.endsWith("%")).count();
    if (arguments.commas() && percents != 0 && percents != channels.size()) {
      return null;
    }
    float[] rgb = new float[3];
    for (int index = 0; index < 3; index++) {
      String channel = channels.get(index);
      double value =
          channel.endsWith("%") ? number(channel.substring(0, channel.length() - 1)) / 100 : number(channel) / CHANNEL_MAX;
      if (Double.isNaN(value)) {
        return null;
      }
      rgb[index] = (float) clamp(value);
    }
    return withAlpha(rgb, arguments.alpha());
  }

  /** hsl()・hsla() のかっこの中。読めなければ null。 */
  static SvgColor hsl(String inside) {
    Arguments arguments = arguments(inside);
    if (arguments == null) {
      return null;
    }
    List<String> channels = arguments.channels();
    double hue = hueDeg(channels.get(0));
    // カンマ区切りの古い書き方では、彩度と明度を百分率で書く。空白区切りでは数（0〜100）も書ける。
    double saturation = percent(channels.get(1), !arguments.commas());
    double lightness = percent(channels.get(2), !arguments.commas());
    if (Double.isNaN(hue) || Double.isNaN(saturation) || Double.isNaN(lightness)) {
      return null;
    }
    return withAlpha(hslToRgb(hue, clamp(saturation), clamp(lightness)), arguments.alpha());
  }

  private static SvgColor withAlpha(float[] rgb, String alphaText) {
    double alpha = 1;
    if (alphaText != null) {
      alpha = alphaText.endsWith("%") ? number(alphaText.substring(0, alphaText.length() - 1)) / 100 : number(alphaText);
      if (Double.isNaN(alpha)) {
        return null;
      }
    }
    return new SvgColor(rgb[0], rgb[1], rgb[2], (float) clamp(alpha));
  }

  /** 色相（度）。単位は deg・rad・grad・turn、なければ度。 */
  private static double hueDeg(String text) {
    String[][] units = {{"deg", "1"}, {"grad", "0.9"}, {"rad", String.valueOf(180 / Math.PI)}, {"turn", "360"}};
    for (String[] unit : units) {
      if (text.endsWith(unit[0])) {
        return number(text.substring(0, text.length() - unit[0].length())) * Double.parseDouble(unit[1]);
      }
    }
    return number(text);
  }

  /** 百分率を 0〜1 にする。allowNumber なら % のない数（0〜100）も読む。 */
  private static double percent(String text, boolean allowNumber) {
    if (text.endsWith("%")) {
      return number(text.substring(0, text.length() - 1)) / 100;
    }
    return allowNumber ? number(text) / 100 : Double.NaN;
  }

  /** CSS の hsl から RGB への変換（CSS Color Module Level 4 の hslToRgb）。 */
  private static float[] hslToRgb(double hueDeg, double saturation, double lightness) {
    double hue = ((hueDeg % FULL_TURN_DEG) + FULL_TURN_DEG) % FULL_TURN_DEG;
    float[] rgb = new float[3];
    int[] offsets = {0, 8, 4};
    for (int index = 0; index < 3; index++) {
      double k = (offsets[index] + hue / 30) % 12;
      double a = saturation * Math.min(lightness, 1 - lightness);
      rgb[index] = (float) clamp(lightness - a * Math.max(-1, Math.min(Math.min(k - 3, 9 - k), 1)));
    }
    return rgb;
  }

  /** 数。読めない・有限でない値は NaN。 */
  private static double number(String text) {
    String trimmed = text.trim();
    if (!NUMBER.matcher(trimmed).matches()) {
      return Double.NaN;
    }
    double value = Double.parseDouble(trimmed);
    return Double.isFinite(value) ? value : Double.NaN;
  }

  private static double clamp(double value) {
    return Math.max(0, Math.min(1, value));
  }
}
