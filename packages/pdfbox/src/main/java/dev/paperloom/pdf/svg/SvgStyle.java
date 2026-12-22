package dev.paperloom.pdf.svg;

import java.util.HashMap;
import java.util.Map;
import org.w3c.dom.Element;

/**
 * 要素の見た目（塗り・線・文字）。親から引き継ぐ値は親の SvgStyle から写し、要素の属性・CSS・style 属性で上書きする。
 */
final class SvgStyle {

  /**
   * 塗りか線の指定。色（color）か、グラデーションの参照（gradientId）。どちらも null なら塗らない。参照と色の両方が
   * あれば、色は参照先のグラデーションがないときの代わり（url(#id) red の red）。
   */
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
  /** 切り抜き（clipPath の中の図形）の規則。 */
  boolean clipEvenOdd;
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
  /** 入れ子の svg・symbol の枠からはみ出した中身も描くか。 */
  boolean overflowVisible;

  /** 大きさの指定がない SVG の大きさ（ブラウザの既定の 300×150）。 */
  static final double DEFAULT_VIEWPORT_WIDTH = 300;
  static final double DEFAULT_VIEWPORT_HEIGHT = 150;

  SvgStyle inherit() {
    SvgStyle child = new SvgStyle();
    child.fill = fill;
    child.stroke = stroke;
    child.fillOpacity = fillOpacity;
    child.strokeOpacity = strokeOpacity;
    child.evenOdd = evenOdd;
    child.clipEvenOdd = clipEvenOdd;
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
    properties.putAll(SvgValues.declarations(element.getAttribute("style")));
    // color を先に決める（currentColor の参照先）。読めない色は指定がないものとして、親の色のまま。
    if (properties.containsKey("color")) {
      SvgColor color = SvgColor.parse(properties.get("color"), style.color);
      style.color = color == null ? style.color : color;
    }
    properties.forEach(style::apply);
    return style;
  }

  private static final String[] PROPERTIES = {
    "fill", "stroke", "fill-opacity", "stroke-opacity", "fill-rule", "clip-rule", "stroke-width", "stroke-linecap", "stroke-linejoin",
    "stroke-miterlimit", "stroke-dasharray", "stroke-dashoffset", "font-size", "font-family", "font-weight", "text-anchor",
    "color", "visibility", "display", "opacity", "clip-path", "overflow"
  };

  /** 線を引く指定があるか。 */
  boolean hasStroke() {
    return !stroke.isNone() && strokeWidth > 0;
  }

  /** PDF と java.awt に渡す破線の並び。奇数個なら2回繰り返す（SVG の規則）。実線なら空。 */
  float[] dashPattern() {
    float[] dash = new float[dashArray.length % 2 == 0 ? dashArray.length : dashArray.length * 2];
    for (int index = 0; index < dash.length; index++) {
      dash[index] = (float) dashArray[index % dashArray.length];
    }
    return dash;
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
      case "fill-opacity" -> fillOpacity = SvgValues.unit(text);
      case "stroke-opacity" -> strokeOpacity = SvgValues.unit(text);
      case "fill-rule" -> evenOdd = text.equals("evenodd");
      case "clip-rule" -> clipEvenOdd = text.equals("evenodd");
      case "stroke-width" -> strokeWidth = SvgValues.nonNegative(SvgGeometry.length(text, -1, viewportDiagonal()), strokeWidth);
      case "stroke-linecap" -> lineCap = text.equals("round") ? 1 : text.equals("square") ? 2 : 0;
      case "stroke-linejoin" -> lineJoin = text.equals("round") ? 1 : text.equals("bevel") ? 2 : 0;
      case "stroke-miterlimit" -> miterLimit = SvgValues.miterLimit(text, miterLimit);
      case "stroke-dasharray" -> dashArray = SvgValues.dashArray(text, dashArray);
      case "stroke-dashoffset" -> dashOffset = SvgGeometry.length(text, dashOffset, viewportDiagonal());
      case "font-size" -> fontSize = SvgValues.fontSize(text, fontSize);
      case "font-family" -> fontFamily = text;
      case "font-weight" -> bold = SvgValues.bold(text, bold);
      case "text-anchor" -> textAnchor = text;
      case "visibility" -> visible = !text.equals("hidden") && !text.equals("collapse");
      case "display" -> displayNone = text.equals("none");
      case "opacity" -> opacity *= SvgValues.unit(text);
      case "overflow" -> overflowVisible = text.equals("visible") || text.equals("auto");
      case "clip-path" -> clipPath = SvgValues.urlId(text);
      default -> {
        // 扱わない属性。
      }
    }
  }

  /** 塗りか線の指定。読めない色は指定がないものとして current のまま。 */
  private Paint paintOr(String text, Paint current) {
    String id = SvgValues.urlId(text);
    if (id != null) {
      return new Paint(SvgColor.parse(SvgValues.urlFallback(text), color), id);
    }
    if (SvgColor.isNone(text)) {
      return Paint.NONE;
    }
    SvgColor parsed = SvgColor.parse(text, color);
    return parsed == null ? current : new Paint(parsed, null);
  }
}
