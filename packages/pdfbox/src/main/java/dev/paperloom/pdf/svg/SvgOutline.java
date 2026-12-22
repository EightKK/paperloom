package dev.paperloom.pdf.svg;

import java.awt.BasicStroke;
import java.awt.Shape;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.util.ArrayList;
import java.util.List;

/** 命令の並び（{@link SvgPath.Segment}）と java.awt の図形の橋渡し。線の輪郭のように、図形の計算を java.awt に任せるときに使う。 */
final class SvgOutline {

  /** 破線の1本の輪郭になる命令の数の目安（描く量を数えるため）。 */
  private static final int SEGMENTS_PER_DASH = 10;

  private SvgOutline() {}

  static Path2D toPath(List<SvgPath.Segment> segments, boolean evenOdd) {
    Path2D path = new Path2D.Double(evenOdd ? Path2D.WIND_EVEN_ODD : Path2D.WIND_NON_ZERO, segments.size() + 1);
    for (SvgPath.Segment segment : segments) {
      double[] p = segment.points();
      if (segment.type() == 'M') {
        path.moveTo(p[0], p[1]);
      } else if (path.getCurrentPoint() != null) {
        switch (segment.type()) {
          case 'L' -> path.lineTo(p[0], p[1]);
          case 'C' -> path.curveTo(p[0], p[1], p[2], p[3], p[4], p[5]);
          default -> path.closePath();
        }
      }
    }
    return path;
  }

  static List<SvgPath.Segment> fromShape(Shape shape) {
    List<SvgPath.Segment> segments = new ArrayList<>();
    double[] p = new double[6];
    double x = 0;
    double y = 0;
    for (PathIterator iterator = shape.getPathIterator(null); !iterator.isDone(); iterator.next()) {
      switch (iterator.currentSegment(p)) {
        case PathIterator.SEG_MOVETO -> segments.add(new SvgPath.Segment('M', new double[] {p[0], p[1]}));
        case PathIterator.SEG_LINETO -> segments.add(new SvgPath.Segment('L', new double[] {p[0], p[1]}));
        case PathIterator.SEG_QUADTO -> segments.add(SvgPath.quadratic(x, y, p[0], p[1], p[2], p[3]));
        case PathIterator.SEG_CUBICTO -> segments.add(new SvgPath.Segment('C', p.clone()));
        default -> segments.add(new SvgPath.Segment('Z', new double[0]));
      }
      double[] points = segments.get(segments.size() - 1).points();
      if (points.length > 0) {
        x = points[points.length - 2];
        y = points[points.length - 1];
      }
    }
    return segments;
  }

  /** 線の輪郭。PDF ではグラデーションで線を引けないので、輪郭の形で切り抜いてグラデーションで塗る。 */
  static List<SvgPath.Segment> ofStroke(List<SvgPath.Segment> segments, SvgStyle style, SvgDrawBudget budget) {
    float width = (float) style.strokeWidth;
    float miterLimit = (float) Math.max(1, style.miterLimit);
    float[] dash = style.dashPattern();
    BasicStroke stroke;
    if (dash.length == 0) {
      stroke = new BasicStroke(width, style.lineCap, style.lineJoin, miterLimit);
    } else {
      // 細かい破線の長い線は、わずかな命令から大量の輪郭になる。作る前に数えて上限で止める。
      double period = 0;
      for (float length : dash) {
        period += length;
      }
      budget.count((long) Math.min(length(segments) / period * dash.length * SEGMENTS_PER_DASH, SvgDrawBudget.MAX_DRAW_WORK + 1.0));
      stroke = new BasicStroke(width, style.lineCap, style.lineJoin, miterLimit, dash, dashPhase(style.dashOffset, period));
    }
    return fromShape(stroke.createStrokedShape(toPath(segments, false)));
  }

  /** 破線の始まりの位置。java.awt は負の値を受け付けないので、破線の1周期の中の同じ位置に直す。 */
  private static float dashPhase(double offset, double period) {
    double phase = offset % period;
    return (float) (phase < 0 ? phase + period : phase);
  }

  /** 線の長さの上限の見積もり（曲線は制御点を結ぶ長さ）。 */
  private static double length(List<SvgPath.Segment> segments) {
    double total = 0;
    double x = 0;
    double y = 0;
    for (SvgPath.Segment segment : segments) {
      double[] p = segment.points();
      for (int index = 0; index + 1 < p.length; index += 2) {
        total += segment.type() == 'M' ? 0 : Math.hypot(p[index] - x, p[index + 1] - y);
        x = p[index];
        y = p[index + 1];
      }
    }
    return total;
  }
}
