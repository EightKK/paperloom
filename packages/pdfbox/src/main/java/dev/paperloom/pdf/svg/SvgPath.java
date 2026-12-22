package dev.paperloom.pdf.svg;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.DoubleStream;
import org.apache.pdfbox.util.Matrix;

/**
 * パスの命令の並び。パスのデータ（d 属性）を、移動・直線・3次ベジェ曲線・閉じるの命令に直す。基本図形
 * （{@link SvgShapes}）も同じ命令の並びにして、描くところ（{@link SvgPainter}）は命令の並びだけを扱う。
 */
final class SvgPath {

  /** パスの命令。type は M・L・C・Z のどれか（ほかの命令はこの4つに直す）。 */
  record Segment(char type, double[] points) {}

  private SvgPath() {}

  /**
   * パスのデータを命令の並びにする。誤り（数が足りない・読めない数・旗が 0 か 1 でないなど）があれば、SVG の仕様の
   * とおり、誤りの手前までの命令を返す。
   */
  static List<Segment> parse(String data) {
    List<Segment> segments = new ArrayList<>();
    if (data == null) {
      return segments;
    }
    try {
      read(new SvgPathReader(data), segments);
    } catch (IllegalArgumentException error) {
      // 誤りの手前まで（segments に読み終えた命令だけが入っている）を描く。
    }
    return segments;
  }

  private static void read(SvgPathReader reader, List<Segment> segments) {
    double x = 0;
    double y = 0;
    double startX = 0;
    double startY = 0;
    double controlX = 0;
    double controlY = 0;
    char previous = ' ';
    char command = ' ';
    while (reader.hasMore()) {
      if (reader.atCommand()) {
        command = reader.command();
      } else if (command == ' ') {
        break;
      }
      boolean relative = Character.isLowerCase(command);
      char executed = Character.toUpperCase(command);
      double ox = relative ? x : 0;
      double oy = relative ? y : 0;
      switch (Character.toUpperCase(command)) {
        case 'M' -> {
          x = ox + reader.number();
          y = oy + reader.number();
          startX = x;
          startY = y;
          add(segments, new Segment('M', new double[] {x, y}));
          // M の後に続く座標は L として読む。
          command = relative ? 'l' : 'L';
        }
        case 'L' -> {
          x = ox + reader.number();
          y = oy + reader.number();
          add(segments, new Segment('L', new double[] {x, y}));
        }
        case 'H' -> {
          x = ox + reader.number();
          add(segments, new Segment('L', new double[] {x, y}));
        }
        case 'V' -> {
          y = oy + reader.number();
          add(segments, new Segment('L', new double[] {x, y}));
        }
        case 'C' -> {
          double x1 = ox + reader.number();
          double y1 = oy + reader.number();
          controlX = ox + reader.number();
          controlY = oy + reader.number();
          x = ox + reader.number();
          y = oy + reader.number();
          add(segments, new Segment('C', new double[] {x1, y1, controlX, controlY, x, y}));
        }
        case 'S' -> {
          boolean smooth = previous == 'C' || previous == 'S';
          double x1 = smooth ? 2 * x - controlX : x;
          double y1 = smooth ? 2 * y - controlY : y;
          controlX = ox + reader.number();
          controlY = oy + reader.number();
          x = ox + reader.number();
          y = oy + reader.number();
          add(segments, new Segment('C', new double[] {x1, y1, controlX, controlY, x, y}));
        }
        case 'Q' -> {
          double qx = ox + reader.number();
          double qy = oy + reader.number();
          double nx = ox + reader.number();
          double ny = oy + reader.number();
          add(segments, quadratic(x, y, qx, qy, nx, ny));
          controlX = qx;
          controlY = qy;
          x = nx;
          y = ny;
        }
        case 'T' -> {
          boolean smooth = previous == 'Q' || previous == 'T';
          double qx = smooth ? 2 * x - controlX : x;
          double qy = smooth ? 2 * y - controlY : y;
          double nx = ox + reader.number();
          double ny = oy + reader.number();
          add(segments, quadratic(x, y, qx, qy, nx, ny));
          controlX = qx;
          controlY = qy;
          x = nx;
          y = ny;
        }
        case 'A' -> {
          double rx = reader.number();
          double ry = reader.number();
          double rotation = reader.number();
          boolean large = reader.flag();
          boolean sweep = reader.flag();
          double nx = ox + reader.number();
          double ny = oy + reader.number();
          for (Segment segment : SvgArc.toCurves(x, y, rx, ry, rotation, large, sweep, nx, ny)) {
            add(segments, segment);
          }
          x = nx;
          y = ny;
        }
        case 'Z' -> {
          add(segments, new Segment('Z', new double[0]));
          x = startX;
          y = startY;
          command = ' ';
        }
        default -> {
          return;
        }
      }
      previous = executed;
    }
  }

  /**
   * 命令を足す。相対座標を足し合わせて単精度（PDF の数）に収まらなくなった座標は、読めない数と同じく誤りにする。
   */
  private static void add(List<Segment> segments, Segment segment) {
    for (double value : segment.points()) {
      if (!SvgGeometry.isUsable(value)) {
        throw new IllegalArgumentException("パスの座標が大きすぎます");
      }
    }
    segments.add(segment);
  }

  /** 2次ベジェ曲線を3次ベジェ曲線の命令にする。 */
  static Segment quadratic(double x0, double y0, double qx, double qy, double x, double y) {
    return new Segment(
        'C', new double[] {x0 + 2.0 / 3 * (qx - x0), y0 + 2.0 / 3 * (qy - y0), x + 2.0 / 3 * (qx - x), y + 2.0 / 3 * (qy - y), x, y});
  }

  /** 命令の座標を行列で変換した並び（clipPath の中の図形の transform）。 */
  static List<Segment> transformed(List<Segment> segments, Matrix matrix) {
    List<Segment> result = new ArrayList<>();
    for (Segment segment : segments) {
      double[] p = segment.points().clone();
      for (int index = 0; index + 1 < p.length; index += 2) {
        double x = p[index];
        double y = p[index + 1];
        p[index] = matrix.getScaleX() * x + matrix.getShearX() * y + matrix.getTranslateX();
        p[index + 1] = matrix.getShearY() * x + matrix.getScaleY() * y + matrix.getTranslateY();
      }
      result.add(new Segment(segment.type(), p));
    }
    return result;
  }

  /**
   * 向き（座標の並びで囲む面積の符号）をそろえた命令の並び。向きの違う図形を1つのパスにまとめて非ゼロの規則で塗ると、
   * 重なりが打ち消し合って穴が空く。図形の中の穴は、外側と逆の向きのまま残る。
   */
  static List<Segment> clockwise(List<Segment> segments) {
    return signedArea(segments) < 0 ? reversed(segments) : segments;
  }

  /** 囲む面積の2倍（曲線は制御点を結んだ多角形で近似する）。符号だけを使う。 */
  private static double signedArea(List<Segment> segments) {
    double area = 0;
    double[] start = {0, 0};
    double[] last = {0, 0};
    for (Segment segment : segments) {
      double[] p = segment.points();
      if (segment.type() == 'M') {
        area += last[0] * start[1] - start[0] * last[1];
        start = p;
        last = p;
        continue;
      }
      for (int index = 0; index + 1 < p.length; index += 2) {
        area += last[0] * p[index + 1] - p[index] * last[1];
        last = new double[] {p[index], p[index + 1]};
      }
    }
    return area + last[0] * start[1] - start[0] * last[1];
  }

  /** 逆の向きにたどる命令の並び。ひと続きの線ごとに逆にして閉じる（塗りと切り抜きに使うので、閉じても領域は変わらない）。 */
  private static List<Segment> reversed(List<Segment> segments) {
    List<Segment> result = new ArrayList<>();
    int end = segments.size();
    while (end > 0) {
      int start = end - 1;
      while (start > 0 && segments.get(start).type() != 'M') {
        start--;
      }
      reverse(segments.subList(start, end), result);
      end = start;
    }
    return result;
  }

  private static void reverse(List<Segment> part, List<Segment> result) {
    List<Segment> drawn = part.stream().filter(segment -> segment.type() != 'Z').toList();
    if (drawn.isEmpty()) {
      return;
    }
    result.add(new Segment('M', endOf(drawn.get(drawn.size() - 1))));
    for (int index = drawn.size() - 1; index > 0; index--) {
      double[] p = drawn.get(index).points();
      double[] to = endOf(drawn.get(index - 1));
      result.add(
          drawn.get(index).type() == 'C'
              ? new Segment('C', new double[] {p[2], p[3], p[0], p[1], to[0], to[1]})
              : new Segment('L', to));
    }
    result.add(new Segment('Z', new double[0]));
  }

  private static double[] endOf(Segment segment) {
    double[] p = segment.points();
    return new double[] {p[p.length - 2], p[p.length - 1]};
  }

  /** 図形の囲み [x, y, 幅, 高さ]（objectBoundingBox の基準）。曲線は、制御点ではなく曲線の通るところで決める。 */
  static double[] bounds(List<Segment> segments) {
    double[] min = {Double.MAX_VALUE, Double.MAX_VALUE};
    double[] max = {-Double.MAX_VALUE, -Double.MAX_VALUE};
    double[] last = {0, 0};
    for (Segment segment : segments) {
      if (segment.type() == 'Z') {
        continue;
      }
      double[] p = segment.points();
      double[] end = endOf(segment);
      for (int axis = 0; axis < 2; axis++) {
        min[axis] = Math.min(min[axis], end[axis]);
        max[axis] = Math.max(max[axis], end[axis]);
        if (segment.type() == 'C') {
          for (double value : turningPoints(last[axis], p[axis], p[axis + 2], p[axis + 4])) {
            min[axis] = Math.min(min[axis], value);
            max[axis] = Math.max(max[axis], value);
          }
        }
      }
      last = end;
    }
    return new double[] {min[0], min[1], max[0] - min[0], max[1] - min[1]};
  }

  /** 3次ベジェ曲線の1つの座標が、途中で折り返すときの値（微分が 0 になる t が 0〜1 の間にあるところ）。 */
  private static double[] turningPoints(double p0, double p1, double p2, double p3) {
    double a = 3 * (p1 - p2) + p3 - p0;
    double b = 2 * (p0 - 2 * p1 + p2);
    double c = p1 - p0;
    double root = Math.sqrt(b * b - 4 * a * c);
    // a が 0（2次以下の曲線）でも割り算にならない形の解の公式を使う。解がなければ NaN になり、範囲の外として除かれる。
    double q = -(b + Math.copySign(root, b)) / 2;
    return DoubleStream.of(q / a, c / q)
        .filter(t -> t > 0 && t < 1)
        .map(t -> (1 - t) * (1 - t) * ((1 - t) * p0 + 3 * t * p1) + t * t * (3 * (1 - t) * p2 + t * p3))
        .toArray();
  }
}
