package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.json.JsonObject;

/**
 * 線と四角形（line・rect・rule と box の塗り・枠線）を描く。
 * 枠線は図形の内側に収める（線の中心が、太さの半分だけ内側を通る）。破線・点線は線の太さに合わせた間隔にする。
 */
public final class ShapeDrawer {

  /** 破線・点線の間隔（mm）の最小値。 */
  private static final double MIN_DASH_MM = 1;
  private static final double MIN_DASH_GAP_MM = 0.6;
  private static final double MIN_DOT_GAP_MM = 0.5;

  private ShapeDrawer() {}

  /** box の背景。子より先に描く。 */
  static void boxFill(JsonObject box, Rect rect, Canvas canvas) {
    if (box.has("fill")) {
      canvas.fillRect(rect, box.string("fill"));
    }
  }

  /** box の枠線。子の上に重ねて描く。 */
  static void boxStroke(JsonObject box, Rect rect, Canvas canvas) {
    if (box.has("stroke")) {
      double strokeMm = box.number("strokeWidthMm", Defaults.LINE_MM);
      canvas.roundRect(rect.inset(strokeMm / 2), 0, null, box.string("stroke"), strokeMm);
    }
  }

  static void rect(JsonObject shape, Rect rect, Canvas canvas) {
    double strokeMm = shape.has("stroke") ? shape.number("strokeWidthMm", Defaults.LINE_MM) : 0;
    canvas.roundRect(
        rect.inset(strokeMm / 2),
        shape.number("radiusMm", 0),
        shape.string("fill", null),
        shape.string("stroke", null),
        strokeMm);
  }

  /** line 部品。位置は親の box の左上から。 */
  static void line(JsonObject line, Rect parent, Canvas canvas) {
    double thickness = line.number("thicknessMm", Defaults.LINE_MM);
    String style = line.string("style", Defaults.LINE_STYLE);
    canvas.line(
        parent.x() + line.number("xMm"),
        parent.y() + line.number("yMm"),
        parent.x() + line.number("toXMm"),
        parent.y() + line.number("toYMm"),
        thickness,
        line.string("color", Defaults.LINE_COLOR),
        dashOf(style, thickness),
        "dotted".equals(style) ? Canvas.CAP_ROUND : Canvas.CAP_BUTT);
  }

  /** rule 部品。高さは線の太さで、縦の中央に横線を引く。 */
  static void rule(JsonObject rule, Rect rect, Canvas canvas) {
    double thickness = rule.number("thicknessMm", Defaults.LINE_MM);
    String style = rule.string("style", Defaults.LINE_STYLE);
    double y = rect.y() + rect.height() / 2;
    canvas.line(
        rect.x(),
        y,
        rect.right(),
        y,
        thickness,
        rule.string("color", Defaults.LINE_COLOR),
        dashOf(style, thickness),
        "dotted".equals(style) ? Canvas.CAP_ROUND : Canvas.CAP_BUTT);
  }

  /** 固定行数の表の罫線。端は線の太さの半分だけ伸ばす（SVG の stroke-linecap: square）。 */
  public static void gridLine(
      double x1, double y1, double x2, double y2, double thickness, String color, Canvas canvas) {
    canvas.line(x1, y1, x2, y2, thickness, color, new double[0], Canvas.CAP_SQUARE);
  }

  /** 破線・点線の長さと間隔（mm）。実線は空。 */
  static double[] dashOf(String style, double thickness) {
    return switch (style) {
      case "dashed" ->
          new double[] {Math.max(thickness * 4, MIN_DASH_MM), Math.max(thickness * 2, MIN_DASH_GAP_MM)};
      case "dotted" -> new double[] {0, Math.max(thickness * 2, MIN_DOT_GAP_MM)};
      default -> new double[0];
    };
  }
}
