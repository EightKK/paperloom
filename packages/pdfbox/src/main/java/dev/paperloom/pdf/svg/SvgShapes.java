package dev.paperloom.pdf.svg;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;

/**
 * SVG の基本図形（rect・circle・ellipse・line・polyline・polygon）を、パスの命令の並びにする。
 * 図形の長さの百分率は、横の長さは幅、縦の長さは高さ、どちらでもない長さ（半径）は対角線に対する割合にする。
 */
final class SvgShapes {

  /** 円弧をベジェ曲線で近似する係数（draw の Canvas の角の丸みと同じ値）。 */
  private static final double KAPPA = 0.5522847498;

  private SvgShapes() {}

  /** rect（角の丸みを含む）。幅か高さが 0 以下なら空（SVG の仕様で描かない）。 */
  static List<SvgGeometry.Segment> rect(Element element, SvgStyle style) {
    double x = SvgGeometry.length(element.getAttribute("x"), 0, style.viewportWidth());
    double y = SvgGeometry.length(element.getAttribute("y"), 0, style.viewportHeight());
    double w = SvgGeometry.length(element.getAttribute("width"), 0, style.viewportWidth());
    double h = SvgGeometry.length(element.getAttribute("height"), 0, style.viewportHeight());
    if (w <= 0 || h <= 0) {
      return List.of();
    }
    double rx = SvgGeometry.length(element.getAttribute("rx"), -1, style.viewportWidth());
    double ry = SvgGeometry.length(element.getAttribute("ry"), -1, style.viewportHeight());
    if (rx < 0) {
      rx = Math.max(ry, 0);
    }
    if (ry < 0) {
      ry = rx;
    }
    rx = Math.min(rx, w / 2);
    ry = Math.min(ry, h / 2);
    List<SvgGeometry.Segment> segments = new ArrayList<>();
    if (rx == 0 || ry == 0) {
      segments.add(new SvgGeometry.Segment('M', new double[] {x, y}));
      segments.add(new SvgGeometry.Segment('L', new double[] {x + w, y}));
      segments.add(new SvgGeometry.Segment('L', new double[] {x + w, y + h}));
      segments.add(new SvgGeometry.Segment('L', new double[] {x, y + h}));
      segments.add(new SvgGeometry.Segment('Z', new double[0]));
      return segments;
    }
    double kx = rx * KAPPA;
    double ky = ry * KAPPA;
    segments.add(new SvgGeometry.Segment('M', new double[] {x + rx, y}));
    segments.add(new SvgGeometry.Segment('L', new double[] {x + w - rx, y}));
    segments.add(new SvgGeometry.Segment('C', new double[] {x + w - rx + kx, y, x + w, y + ry - ky, x + w, y + ry}));
    segments.add(new SvgGeometry.Segment('L', new double[] {x + w, y + h - ry}));
    segments.add(new SvgGeometry.Segment('C', new double[] {x + w, y + h - ry + ky, x + w - rx + kx, y + h, x + w - rx, y + h}));
    segments.add(new SvgGeometry.Segment('L', new double[] {x + rx, y + h}));
    segments.add(new SvgGeometry.Segment('C', new double[] {x + rx - kx, y + h, x, y + h - ry + ky, x, y + h - ry}));
    segments.add(new SvgGeometry.Segment('L', new double[] {x, y + ry}));
    segments.add(new SvgGeometry.Segment('C', new double[] {x, y + ry - ky, x + rx - kx, y, x + rx, y}));
    segments.add(new SvgGeometry.Segment('Z', new double[0]));
    return segments;
  }

  /** circle と ellipse。半径が 0 以下なら空。 */
  static List<SvgGeometry.Segment> ellipse(Element element, boolean circle, SvgStyle style) {
    double cx = SvgGeometry.length(element.getAttribute("cx"), 0, style.viewportWidth());
    double cy = SvgGeometry.length(element.getAttribute("cy"), 0, style.viewportHeight());
    double rx =
        circle
            ? SvgGeometry.length(element.getAttribute("r"), 0, style.viewportDiagonal())
            : SvgGeometry.length(element.getAttribute("rx"), 0, style.viewportWidth());
    double ry = circle ? rx : SvgGeometry.length(element.getAttribute("ry"), 0, style.viewportHeight());
    if (rx <= 0 || ry <= 0) {
      return List.of();
    }
    double kx = rx * KAPPA;
    double ky = ry * KAPPA;
    List<SvgGeometry.Segment> segments = new ArrayList<>();
    segments.add(new SvgGeometry.Segment('M', new double[] {cx + rx, cy}));
    segments.add(new SvgGeometry.Segment('C', new double[] {cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry}));
    segments.add(new SvgGeometry.Segment('C', new double[] {cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy}));
    segments.add(new SvgGeometry.Segment('C', new double[] {cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry}));
    segments.add(new SvgGeometry.Segment('C', new double[] {cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy}));
    segments.add(new SvgGeometry.Segment('Z', new double[0]));
    return segments;
  }

  static List<SvgGeometry.Segment> line(Element element, SvgStyle style) {
    double width = style.viewportWidth();
    double height = style.viewportHeight();
    return List.of(
        new SvgGeometry.Segment(
            'M',
            new double[] {
              SvgGeometry.length(element.getAttribute("x1"), 0, width), SvgGeometry.length(element.getAttribute("y1"), 0, height)
            }),
        new SvgGeometry.Segment(
            'L',
            new double[] {
              SvgGeometry.length(element.getAttribute("x2"), 0, width), SvgGeometry.length(element.getAttribute("y2"), 0, height)
            }));
  }

  /** polyline と polygon（closed なら閉じる）。 */
  static List<SvgGeometry.Segment> poly(Element element, boolean closed) {
    double[] points = SvgGeometry.numbers(element.getAttribute("points"));
    List<SvgGeometry.Segment> segments = new ArrayList<>();
    for (int index = 0; index + 1 < points.length; index += 2) {
      segments.add(new SvgGeometry.Segment(index == 0 ? 'M' : 'L', new double[] {points[index], points[index + 1]}));
    }
    if (closed && !segments.isEmpty()) {
      segments.add(new SvgGeometry.Segment('Z', new double[0]));
    }
    return segments;
  }
}
