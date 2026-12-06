package dev.paperloom.pdf.svg;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.w3c.dom.Element;

/**
 * 要素の見た目（塗り・線・文字）。親から引き継ぐ値は親の SvgStyle から写し、要素の属性・CSS・style 属性で上書きする。
 */
final class SvgStyle {

  /** 塗りか線の指定。色（color）か、グラデーションの参照（gradientId）。どちらも null なら塗らない。 */
  record Paint(SvgColor color, String gradientId) {

    static final Paint NONE = new Paint(null, null);

    boolean isNone() {
      return color == null && gradientId == null;
    }
  }

  Paint fill = new Paint(SvgColor.BLACK, null);
  Paint stroke = Paint.NONE;
  double fillOpacity = 1;
  double strokeOpacity = 1;
  boolean evenOdd;
  double strokeWidth = 1;
  int lineCap;
  int lineJoin;
  double miterLimit = 4;
  double[] dashArray = new double[0];
  double dashOffset;
  double fontSize = 16;
  String fontFamily = "";
  boolean bold;
  String textAnchor = "start";
  SvgColor color = SvgColor.BLACK;
  boolean visible = true;
  /** 親までの不透明度を掛け合わせた値（group の opacity を子の塗りと線に掛けて近似する）。 */
  double opacity = 1;
  /**
   * 長さの百分率の基準にするビューポートの幅と高さ（ルートの viewBox、入れ子の svg・symbol の中ではその大きさ）。
   * 子に引き継ぐ。
   */
  double[] viewport = {DEFAULT_VIEWPORT_WIDTH, DEFAULT_VIEWPORT_HEIGHT};
  /** この要素だけの値（引き継がない）。 */
  boolean displayNone;
  String clipPath;

  /** 大きさの指定がない SVG の大きさ（ブラウザの既定の 300×150）。 */
  static final double DEFAULT_VIEWPORT_WIDTH = 300;
  static final double DEFAULT_VIEWPORT_HEIGHT = 150;
  private static final double BOLD_WEIGHT = 600;
  private static final double MIN_WEIGHT = 1;
  private static final double MAX_WEIGHT = 1000;
  private static final Pattern PLAIN_NUMBER =
      Pattern.compile("[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?");

  SvgStyle inherit() {
    SvgStyle child = new SvgStyle();
    child.fill = fill;
    child.stroke = stroke;
    child.fillOpacity = fillOpacity;
    child.strokeOpacity = strokeOpacity;
    child.evenOdd = evenOdd;
    child.strokeWidth = strokeWidth;
    child.lineCap = lineCap;
    child.lineJoin = lineJoin;
    child.miterLimit = miterLimit;
    child.dashArray = dashArray;
    child.dashOffset = dashOffset;
    child.fontSize = fontSize;
    child.fontFamily = fontFamily;
    child.bold = bold;
    child.textAnchor = textAnchor;
    child.color = color;
    child.visible = visible;
    child.opacity = opacity;
    child.viewport = viewport;
    return child;
  }

  /** 要素の見た目。属性（表示属性）、CSS の規則、style 属性の順に上書きする。 */
  static SvgStyle of(Element element, SvgStyle parent, Map<String, String> cssDeclarations) {
    SvgStyle style = parent.inherit();
    Map<String, String> properties = new HashMap<>();
    for (String name : PROPERTIES) {
      if (element.hasAttribute(name)) {
        properties.put(name, element.getAttribute(name));
      }
    }
    properties.putAll(cssDeclarations);
    properties.putAll(declarations(element.getAttribute("style")));
    // color を先に決める（currentColor の参照先）。読めない色は指定がないものとして、親の色のまま。
    if (properties.containsKey("color")) {
      SvgColor color = SvgColor.parse(properties.get("color"), style.color);
      style.color = color == null ? style.color : color;
    }
    properties.forEach(style::apply);
    return style;
  }

  private static final String[] PROPERTIES = {
    "fill", "stroke", "fill-opacity", "stroke-opacity", "fill-rule", "stroke-width", "stroke-linecap", "stroke-linejoin",
    "stroke-miterlimit", "stroke-dasharray", "stroke-dashoffset", "font-size", "font-family", "font-weight", "text-anchor",
    "color", "visibility", "display", "opacity", "clip-path"
  };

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

  /** ビューポートの幅・高さ・対角線の長さ（長さの百分率の基準。対角線は √((幅² + 高さ²) / 2)）。 */
  double viewportWidth() {
    return viewport[0];
  }

  double viewportHeight() {
    return viewport[1];
  }

  double viewportDiagonal() {
    return Math.sqrt((viewport[0] * viewport[0] + viewport[1] * viewport[1]) / 2);
  }

  /**
   * 1つの指定を当てはめる。読めない値は、CSS と同じく指定がないものとして無視する（親から引き継いだ値のまま）。
   * 例外にすると、書き誤り1つで SVG 全体が描けなくなる。
   */
  private void apply(String name, String value) {
    String text = value.trim();
    if (text.equals("inherit")) {
      return;
    }
    switch (name) {
      case "fill" -> fill = paintOr(text, fill);
      case "stroke" -> stroke = paintOr(text, stroke);
      case "fill-opacity" -> fillOpacity = unit(text);
      case "stroke-opacity" -> strokeOpacity = unit(text);
      case "fill-rule" -> evenOdd = text.equals("evenodd");
      case "stroke-width" -> strokeWidth = nonNegative(SvgGeometry.length(text, -1, viewportDiagonal()), strokeWidth);
      case "stroke-linecap" -> lineCap = text.equals("round") ? 1 : text.equals("square") ? 2 : 0;
      case "stroke-linejoin" -> lineJoin = text.equals("round") ? 1 : text.equals("bevel") ? 2 : 0;
      case "stroke-miterlimit" -> miterLimit = miterLimit(text, miterLimit);
      case "stroke-dasharray" -> dashArray = dashArray(text, dashArray);
      case "stroke-dashoffset" -> dashOffset = SvgGeometry.length(text, dashOffset, viewportDiagonal());
      case "font-size" -> fontSize = fontSize(text, fontSize);
      case "font-family" -> fontFamily = text;
      case "font-weight" -> bold = bold(text, bold);
      case "text-anchor" -> textAnchor = text;
      case "visibility" -> visible = !text.equals("hidden") && !text.equals("collapse");
      case "display" -> displayNone = text.equals("none");
      case "opacity" -> opacity *= unit(text);
      case "clip-path" -> clipPath = urlId(text);
      default -> {
        // 扱わない属性。
      }
    }
  }

  /** 塗りか線の指定。読めない色は指定がないものとして current のまま。 */
  private Paint paintOr(String text, Paint current) {
    String id = urlId(text);
    if (id != null) {
      return new Paint(null, id);
    }
    if (SvgColor.isNone(text)) {
      return Paint.NONE;
    }
    SvgColor parsed = SvgColor.parse(text, color);
    return parsed == null ? current : new Paint(parsed, null);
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

  /** 角のとがりの上限。1 より小さい値は SVG では誤りなので無視する。 */
  private static double miterLimit(String text, double parent) {
    double value = SvgGeometry.length(text, parent);
    return value >= 1 ? value : parent;
  }

  private static double nonNegative(double value, double fallback) {
    return value >= 0 ? value : fallback;
  }

  /** 文字の大きさ。百分率と em は親の大きさに対する割合。0 以下や読めない値は無視する。 */
  private static double fontSize(String text, double parent) {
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
  private static boolean bold(String text, boolean parent) {
    switch (text.toLowerCase(Locale.ROOT)) {
      case "bold", "bolder" -> {
        return true;
      }
      case "normal", "lighter" -> {
        return false;
      }
      default -> {
        if (!PLAIN_NUMBER.matcher(text).matches()) {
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
  private static double[] dashArray(String text, double[] parent) {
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

  private static double unit(String text) {
    double value = text.endsWith("%") ? SvgGeometry.length(text.substring(0, text.length() - 1), 100) / 100 : SvgGeometry.length(text, 1);
    return Math.max(0, Math.min(1, value));
  }
}
