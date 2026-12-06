package dev.paperloom.pdf.svg;

import java.util.ArrayList;
import java.util.List;

/** パスの楕円の弧（A 命令）を、3次ベジェ曲線の命令に直す（SVG 仕様の付録 F.6 の手順）。 */
final class SvgArc {

  private SvgArc() {}

  /**
   * (x0, y0) から (x, y) までの弧。半径が 0 か、始点と終点が同じなら直線にする。
   *
   * @param angleDeg 楕円の x 軸の傾き（度）
   * @param large 大きいほうの弧を選ぶか
   * @param sweep 角度の増える向き（時計回り）に描くか
   */
  static List<SvgPath.Segment> toCurves(
      double x0, double y0, double rx, double ry, double angleDeg, boolean large, boolean sweep, double x, double y) {
    List<SvgPath.Segment> result = new ArrayList<>();
    if (rx == 0 || ry == 0 || (x0 == x && y0 == y)) {
      result.add(new SvgPath.Segment('L', new double[] {x, y}));
      return result;
    }
    rx = Math.abs(rx);
    ry = Math.abs(ry);
    double phi = Math.toRadians(angleDeg);
    double cos = Math.cos(phi);
    double sin = Math.sin(phi);
    double dx = (x0 - x) / 2;
    double dy = (y0 - y) / 2;
    double x1 = cos * dx + sin * dy;
    double y1 = -sin * dx + cos * dy;
    double lambda = x1 * x1 / (rx * rx) + y1 * y1 / (ry * ry);
    if (lambda > 1) {
      rx *= Math.sqrt(lambda);
      ry *= Math.sqrt(lambda);
    }
    double numerator = rx * rx * ry * ry - rx * rx * y1 * y1 - ry * ry * x1 * x1;
    double factor = Math.sqrt(Math.max(0, numerator / (rx * rx * y1 * y1 + ry * ry * x1 * x1)));
    if (large == sweep) {
      factor = -factor;
    }
    double cx1 = factor * rx * y1 / ry;
    double cy1 = -factor * ry * x1 / rx;
    double cx = cos * cx1 - sin * cy1 + (x0 + x) / 2;
    double cy = sin * cx1 + cos * cy1 + (y0 + y) / 2;
    double start = Math.atan2((y1 - cy1) / ry, (x1 - cx1) / rx);
    double end = Math.atan2((-y1 - cy1) / ry, (-x1 - cx1) / rx);
    double delta = end - start;
    if (sweep && delta < 0) {
      delta += 2 * Math.PI;
    } else if (!sweep && delta > 0) {
      delta -= 2 * Math.PI;
    }
    int parts = (int) Math.ceil(Math.abs(delta) / (Math.PI / 2) - 1e-9);
    if (parts < 1 || !Double.isFinite(cx) || !Double.isFinite(cy) || !Double.isFinite(rx) || !Double.isFinite(ry)) {
      // 端点が極めて近い（1e-200 など）と、途中の計算が 0 で割って有限でなくなる。描ける大きさの弧ではないので直線にする。
      result.add(new SvgPath.Segment('L', new double[] {x, y}));
      return result;
    }
    double step = delta / parts;
    double k = 4.0 / 3 * Math.tan(step / 4);
    double angle = start;
    for (int index = 0; index < parts; index++) {
      double a1 = angle;
      double a2 = angle + step;
      double[] p1 = ellipsePoint(cx, cy, rx, ry, cos, sin, a1);
      double[] p2 = ellipsePoint(cx, cy, rx, ry, cos, sin, a2);
      double[] d1 = ellipseDerivative(rx, ry, cos, sin, a1);
      double[] d2 = ellipseDerivative(rx, ry, cos, sin, a2);
      result.add(
          new SvgPath.Segment(
              'C', new double[] {p1[0] + k * d1[0], p1[1] + k * d1[1], p2[0] - k * d2[0], p2[1] - k * d2[1], p2[0], p2[1]}));
      angle = a2;
    }
    double[] last = result.get(result.size() - 1).points();
    last[4] = x;
    last[5] = y;
    return result;
  }

  private static double[] ellipsePoint(double cx, double cy, double rx, double ry, double cos, double sin, double angle) {
    double px = rx * Math.cos(angle);
    double py = ry * Math.sin(angle);
    return new double[] {cx + cos * px - sin * py, cy + sin * px + cos * py};
  }

  private static double[] ellipseDerivative(double rx, double ry, double cos, double sin, double angle) {
    double px = -rx * Math.sin(angle);
    double py = ry * Math.cos(angle);
    return new double[] {cos * px - sin * py, sin * px + cos * py};
  }
}
