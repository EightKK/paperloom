package dev.paperloom.pdf.svg;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.LongConsumer;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBoolean;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSFloat;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.graphics.shading.PDShading;
import org.apache.pdfbox.util.Matrix;
import org.w3c.dom.Element;

/**
 * SVG の線形と円形のグラデーション（linearGradient・radialGradient）を、PDF の陰影（shading）で描く。
 * 属性と色の区切りは href の先から継ぐ。色の区切りの不透明度（stop-opacity）は使わない。
 */
final class SvgGradients {

  /** SVG の id と要素（グラデーションと、その継承元を探す）。 */
  private final Map<String, Element> ids;
  private final SvgStyleSheet styleSheet;
  /** ルートの viewBox。userSpaceOnUse の百分率の基準。 */
  private final double[] viewBox;
  /** 描く量を数える処理（SvgDrawBudget の上限で止める）。 */
  private final LongConsumer work;

  SvgGradients(Map<String, Element> ids, SvgStyleSheet styleSheet, double[] viewBox, LongConsumer work) {
    this.ids = ids;
    this.styleSheet = styleSheet;
    this.viewBox = viewBox;
    this.work = work;
  }

  /** id の要素がグラデーションか。 */
  boolean contains(String id) {
    Element element = ids.get(id);
    return element != null && SvgElements.tag(element).endsWith("Gradient");
  }

  /** グラデーションの代わりに使う1色（最初の色の区切り）。色の区切りがなければ null。 */
  SvgColor firstColor(String id) {
    List<double[]> stops = stops(ids.get(id));
    if (stops.isEmpty()) {
      return null;
    }
    double[] first = stops.get(0);
    return new SvgColor((float) first[1], (float) first[2], (float) first[3], 1);
  }

  /**
   * 切り抜いた領域を、id のグラデーションで塗る。id の要素がない・色の区切りがない・描けない変換のときは何もしない。
   *
   * @param box 塗る図形の囲み [x, y, 幅, 高さ]（objectBoundingBox のグラデーションの基準）
   * @param alpha 不透明度（要素と塗りの不透明度を掛けたもの）
   */
  void fill(String id, double[] box, double alpha, PDPageContentStream out) throws IOException {
    Element element = ids.get(id);
    if (element == null) {
      return;
    }
    boolean radial = SvgElements.tag(element).equals("radialGradient");
    List<double[]> stops = stops(element);
    if (stops.isEmpty()) {
      return;
    }
    work.accept(stops.size());
    Element source = element;
    boolean userSpace = "userSpaceOnUse".equals(attribute(source, "gradientUnits"));
    if (!userSpace && (!(box[2] > 0) || !(box[3] > 0))) {
      // 図形の囲みを基準にするグラデーションは、囲みの幅か高さが 0 の図形（水平な線など）では描かない（SVG の仕様）。
      return;
    }
    String transform = attribute(source, "gradientTransform");
    Matrix gradientMatrix = transform == null ? null : SvgGeometry.transform(transform);
    if (gradientMatrix != null && !SvgGeometry.isUsable(gradientMatrix)) {
      return;
    }
    out.saveGraphicsState();
    SvgPainter.alpha(alpha, out);
    if (!userSpace) {
      out.transform(SvgGeometry.matrix(box[2], 0, 0, box[3], box[0], box[1]));
    }
    if (gradientMatrix != null) {
      out.transform(gradientMatrix);
    }
    COSDictionary dictionary = new COSDictionary();
    dictionary.setItem(COSName.COLORSPACE, COSName.DEVICERGB);
    COSArray coords = new COSArray();
    if (radial) {
      double cx = coordinate(source, "cx", userSpace, 0.5);
      double cy = coordinate(source, "cy", userSpace, 0.5);
      double r = coordinate(source, "r", userSpace, 0.5);
      double fx = attribute(source, "fx") == null ? cx : coordinate(source, "fx", userSpace, cx);
      double fy = attribute(source, "fy") == null ? cy : coordinate(source, "fy", userSpace, cy);
      dictionary.setInt(COSName.SHADING_TYPE, PDShading.SHADING_TYPE3);
      for (double value : new double[] {fx, fy, 0, cx, cy, r}) {
        coords.add(new COSFloat((float) value));
      }
    } else {
      dictionary.setInt(COSName.SHADING_TYPE, PDShading.SHADING_TYPE2);
      for (double value :
          new double[] {
            coordinate(source, "x1", userSpace, 0), coordinate(source, "y1", userSpace, 0),
            coordinate(source, "x2", userSpace, 1), coordinate(source, "y2", userSpace, 0)
          }) {
        coords.add(new COSFloat((float) value));
      }
    }
    dictionary.setItem(COSName.COORDS, coords);
    COSArray extend = new COSArray();
    extend.add(COSBoolean.TRUE);
    extend.add(COSBoolean.TRUE);
    dictionary.setItem(COSName.EXTEND, extend);
    dictionary.setItem(COSName.FUNCTION, SvgShadingFunction.of(stops));
    out.shadingFill(PDShading.create(dictionary));
    out.restoreGraphicsState();
  }

  /** 属性の値。なければ href の先（グラデーションの継承）から探す。 */
  private String attribute(Element element, String name) {
    Element current = element;
    for (int depth = 0; current != null && depth < 8; depth++) {
      if (current.hasAttribute(name)) {
        return current.getAttribute(name);
      }
      current = ids.get(SvgElements.href(current));
    }
    return null;
  }

  private double coordinate(Element element, String name, boolean userSpace, double fallback) {
    String value = attribute(element, name);
    if (value == null) {
      return userSpace && fallback != 0 ? fallback * (name.startsWith("x") || name.equals("cx") || name.equals("fx") ? viewBox[2] : viewBox[3]) : fallback;
    }
    String text = value.trim();
    if (text.endsWith("%")) {
      double fraction = SvgGeometry.length(text.substring(0, text.length() - 1), 0) / 100;
      boolean horizontal = name.startsWith("x") || name.equals("cx") || name.equals("fx");
      return userSpace ? fraction * (horizontal ? viewBox[2] : viewBox[3]) : fraction;
    }
    return SvgGeometry.length(text, fallback);
  }

  /** 色の区切りの色。属性、CSS の規則、style 属性の順に上書きする。読めなければ黒。 */
  private SvgColor stopColor(Element stop) {
    Map<String, String> style = styleSheet.declarationsOf(stop);
    style.putAll(SvgValues.declarations(stop.getAttribute("style")));
    SvgColor color = SvgColor.parse(style.getOrDefault("stop-color", stop.getAttribute("stop-color")), SvgColor.BLACK);
    return color == null ? SvgColor.BLACK : color;
  }

  /** 色の区切り（offset, r, g, b）。stop がなければ href の先から。 */
  private List<double[]> stops(Element element) {
    Element current = element;
    for (int depth = 0; current != null && depth < 8; depth++) {
      List<double[]> stops = new ArrayList<>();
      double previous = 0;
      for (Element child : SvgElements.elements(current)) {
        if (!SvgElements.tag(child).equals("stop")) {
          continue;
        }
        String offsetText = child.getAttribute("offset").trim();
        double offset =
            offsetText.endsWith("%") ? SvgGeometry.length(offsetText.substring(0, offsetText.length() - 1), 0) / 100 : SvgGeometry.length(offsetText, 0);
        offset = Math.max(previous, Math.min(1, offset));
        previous = offset;
        SvgColor color = stopColor(child);
        stops.add(new double[] {offset, color.red(), color.green(), color.blue()});
      }
      if (!stops.isEmpty()) {
        return stops;
      }
      current = ids.get(SvgElements.href(current));
    }
    return List.of();
  }
}
