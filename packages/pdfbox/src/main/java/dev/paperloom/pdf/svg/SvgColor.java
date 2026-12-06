package dev.paperloom.pdf.svg;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * SVG の色（#rgb・#rgba・#rrggbb・#rrggbbaa・rgb()・rgba()・hsl()・hsla()・CSS の色の名前）。値は 0〜1 の RGB と
 * 不透明度（alpha）。不透明度は、描くときに塗りや線の不透明度に掛ける。
 *
 * <p>読めない色は null を返し、呼ぶ側は「指定がない」ものとして扱う（CSS と同じく、誤った宣言は無視する）。
 * 例外にすると、色の書き誤り1つで SVG 全体が描けなくなる。
 */
record SvgColor(float red, float green, float blue, float alpha) {

  static final SvgColor BLACK = new SvgColor(0, 0, 0, 1);

  private static final Pattern NUMBER = Pattern.compile("[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?");
  private static final Pattern HEX = Pattern.compile("[0-9a-f]+");
  private static final double FULL_TURN_DEG = 360;
  private static final double CHANNEL_MAX = 255;

  /** CSS Color Module Level 4 の色の名前（148 個）。ブラウザで描く SVG と同じ色にするため、すべてを持つ。 */
  private static final String[] NAMED_COLORS = {
    "aliceblue", "f0f8ff", "antiquewhite", "faebd7", "aqua", "00ffff", "aquamarine", "7fffd4", "azure", "f0ffff",
    "beige", "f5f5dc", "bisque", "ffe4c4", "black", "000000", "blanchedalmond", "ffebcd", "blue", "0000ff",
    "blueviolet", "8a2be2", "brown", "a52a2a", "burlywood", "deb887", "cadetblue", "5f9ea0", "chartreuse", "7fff00",
    "chocolate", "d2691e", "coral", "ff7f50", "cornflowerblue", "6495ed", "cornsilk", "fff8dc", "crimson", "dc143c",
    "cyan", "00ffff", "darkblue", "00008b", "darkcyan", "008b8b", "darkgoldenrod", "b8860b", "darkgray", "a9a9a9",
    "darkgreen", "006400", "darkgrey", "a9a9a9", "darkkhaki", "bdb76b", "darkmagenta", "8b008b", "darkolivegreen", "556b2f",
    "darkorange", "ff8c00", "darkorchid", "9932cc", "darkred", "8b0000", "darksalmon", "e9967a", "darkseagreen", "8fbc8f",
    "darkslateblue", "483d8b", "darkslategray", "2f4f4f", "darkslategrey", "2f4f4f", "darkturquoise", "00ced1",
    "darkviolet", "9400d3", "deeppink", "ff1493", "deepskyblue", "00bfff", "dimgray", "696969", "dimgrey", "696969",
    "dodgerblue", "1e90ff", "firebrick", "b22222", "floralwhite", "fffaf0", "forestgreen", "228b22", "fuchsia", "ff00ff",
    "gainsboro", "dcdcdc", "ghostwhite", "f8f8ff", "gold", "ffd700", "goldenrod", "daa520", "gray", "808080",
    "green", "008000", "greenyellow", "adff2f", "grey", "808080", "honeydew", "f0fff0", "hotpink", "ff69b4",
    "indianred", "cd5c5c", "indigo", "4b0082", "ivory", "fffff0", "khaki", "f0e68c", "lavender", "e6e6fa",
    "lavenderblush", "fff0f5", "lawngreen", "7cfc00", "lemonchiffon", "fffacd", "lightblue", "add8e6", "lightcoral", "f08080",
    "lightcyan", "e0ffff", "lightgoldenrodyellow", "fafad2", "lightgray", "d3d3d3", "lightgreen", "90ee90",
    "lightgrey", "d3d3d3", "lightpink", "ffb6c1", "lightsalmon", "ffa07a", "lightseagreen", "20b2aa",
    "lightskyblue", "87cefa", "lightslategray", "778899", "lightslategrey", "778899", "lightsteelblue", "b0c4de",
    "lightyellow", "ffffe0", "lime", "00ff00", "limegreen", "32cd32", "linen", "faf0e6", "magenta", "ff00ff",
    "maroon", "800000", "mediumaquamarine", "66cdaa", "mediumblue", "0000cd", "mediumorchid", "ba55d3",
    "mediumpurple", "9370db", "mediumseagreen", "3cb371", "mediumslateblue", "7b68ee", "mediumspringgreen", "00fa9a",
    "mediumturquoise", "48d1cc", "mediumvioletred", "c71585", "midnightblue", "191970", "mintcream", "f5fffa",
    "mistyrose", "ffe4e1", "moccasin", "ffe4b5", "navajowhite", "ffdead", "navy", "000080", "oldlace", "fdf5e6",
    "olive", "808000", "olivedrab", "6b8e23", "orange", "ffa500", "orangered", "ff4500", "orchid", "da70d6",
    "palegoldenrod", "eee8aa", "palegreen", "98fb98", "paleturquoise", "afeeee", "palevioletred", "db7093",
    "papayawhip", "ffefd5", "peachpuff", "ffdab9", "peru", "cd853f", "pink", "ffc0cb", "plum", "dda0dd",
    "powderblue", "b0e0e6", "purple", "800080", "rebeccapurple", "663399", "red", "ff0000", "rosybrown", "bc8f8f",
    "royalblue", "4169e1", "saddlebrown", "8b4513", "salmon", "fa8072", "sandybrown", "f4a460", "seagreen", "2e8b57",
    "seashell", "fff5ee", "sienna", "a0522d", "silver", "c0c0c0", "skyblue", "87ceeb", "slateblue", "6a5acd",
    "slategray", "708090", "slategrey", "708090", "snow", "fffafa", "springgreen", "00ff7f", "steelblue", "4682b4",
    "tan", "d2b48c", "teal", "008080", "thistle", "d8bfd8", "tomato", "ff6347", "turquoise", "40e0d0",
    "violet", "ee82ee", "wheat", "f5deb3", "white", "ffffff", "whitesmoke", "f5f5f5", "yellow", "ffff00",
    "yellowgreen", "9acd32",
  };

  private static final Map<String, SvgColor> NAMES = names();

  private static Map<String, SvgColor> names() {
    Map<String, SvgColor> names = new HashMap<>();
    for (int index = 0; index < NAMED_COLORS.length; index += 2) {
      names.put(NAMED_COLORS[index], hex(NAMED_COLORS[index + 1]));
    }
    return Map.copyOf(names);
  }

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
    if (NAMES.containsKey(text)) {
      return NAMES.get(text);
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
      case "rgb", "rgba" -> rgb(arguments(inside));
      case "hsl", "hsla" -> hsl(arguments(inside));
      default -> null;
    };
  }

  /** 16進の色（3・4・6・8 桁）。4 桁と 8 桁の最後は不透明度。 */
  private static SvgColor hex(String digits) {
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

  private static SvgColor rgb(Arguments arguments) {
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

  private static SvgColor hsl(Arguments arguments) {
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
