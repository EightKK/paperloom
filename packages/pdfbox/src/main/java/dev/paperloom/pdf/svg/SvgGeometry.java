package dev.paperloom.pdf.svg;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.util.Matrix;

/** SVG の長さ・数の並び・変換（transform）・パス（d）を読む。 */
final class SvgGeometry {

  private static final Pattern NUMBER = Pattern.compile("[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?");
  private static final Pattern TRANSFORM = Pattern.compile("(matrix|translate|scale|rotate|skewX|skewY)\\s*\\(([^)]*)\\)");

  private SvgGeometry() {}

  /**
   * 長さ（単位なしは px＝ユーザー単位）。読めなければ fallback。百分率は基準がないので読めない値として扱う
   * （基準のある長さは {@link #length(String, double, double)}）。
   */
  static double length(String value, double fallback) {
    return length(value, fallback, Double.NaN);
  }

  /**
   * 長さ。百分率は percentBase（ビューポートの幅・高さ・対角線の長さ）に対する割合にする。
   * 読めない値・有限でない値・単精度（PDF の数）に収まらない値は fallback。
   */
  static double length(String value, double fallback, double percentBase) {
    if (value == null || value.isBlank()) {
      return fallback;
    }
    String text = value.trim().toLowerCase(Locale.ROOT);
    Matcher matcher = NUMBER.matcher(text);
    if (!matcher.lookingAt()) {
      return fallback;
    }
    double number = parse(matcher.group());
    String unit = text.substring(matcher.end()).trim();
    double result =
        switch (unit) {
          case "mm" -> number * 96 / 25.4;
          case "cm" -> number * 96 / 2.54;
          case "in" -> number * 96;
          case "pt" -> number * 96 / 72;
          case "pc" -> number * 16;
          case "%" -> number / 100 * percentBase;
          default -> number;
        };
    return isUsable(result) ? result : fallback;
  }

  /** 数の並び（区切りは空白・カンマ）。読めない数（有限でない値など）があれば、その手前まで。 */
  static double[] numbers(String text) {
    if (text == null) {
      return new double[0];
    }
    List<Double> values = new ArrayList<>();
    Matcher matcher = NUMBER.matcher(text);
    while (matcher.find()) {
      double value = parse(matcher.group());
      if (!isUsable(value)) {
        break;
      }
      values.add(value);
    }
    return values.stream().mapToDouble(Double::doubleValue).toArray();
  }

  /** 数の並び。1つでも読めない数（有限でない値など）があれば null。 */
  static double[] allNumbers(String text) {
    double[] values = numbers(text);
    return values.length == NUMBER.matcher(text).results().count() ? values : null;
  }

  /**
   * 描くのに使える数か。PDF の数は単精度なので、有限でも単精度に収まらない値（1e39 など）は書けない
   * （PDFBox は Infinity を書こうとして例外にする）。SVG の数の誤りとして扱う。
   */
  static boolean isUsable(double value) {
    return Double.isFinite(value) && Math.abs(value) <= Float.MAX_VALUE;
  }

  /** 行列のすべての値が描くのに使えるか（変換を重ねると単精度の範囲を超えることがある）。 */
  static boolean isUsable(Matrix matrix) {
    float[] values = {
      matrix.getScaleX(), matrix.getShearY(), matrix.getShearX(), matrix.getScaleY(), matrix.getTranslateX(), matrix.getTranslateY()
    };
    for (float value : values) {
      if (!Float.isFinite(value)) {
        return false;
      }
    }
    return true;
  }

  private static double parse(String number) {
    return Double.parseDouble(number);
  }

  /**
   * transform 属性を行列にする。SVG の行列 [a b c d e f] は PDF の行列と同じ並び。
   * 読めない数（有限でない値など）を含む指定は、指定がないもの（単位行列）として扱う。
   */
  static Matrix transform(String text) {
    Matrix result = new Matrix();
    if (text == null) {
      return result;
    }
    Matcher matcher = TRANSFORM.matcher(text);
    while (matcher.find()) {
      double[] v = allNumbers(matcher.group(2));
      if (v == null) {
        return new Matrix();
      }
      Matrix step =
          switch (matcher.group(1)) {
            case "matrix" -> v.length >= 6 ? matrix(v[0], v[1], v[2], v[3], v[4], v[5]) : new Matrix();
            case "translate" -> matrix(1, 0, 0, 1, v.length > 0 ? v[0] : 0, v.length > 1 ? v[1] : 0);
            case "scale" -> matrix(v.length > 0 ? v[0] : 1, 0, 0, v.length > 1 ? v[1] : (v.length > 0 ? v[0] : 1), 0, 0);
            case "rotate" -> rotate(v);
            case "skewX" -> matrix(1, 0, Math.tan(Math.toRadians(v.length > 0 ? v[0] : 0)), 1, 0, 0);
            default -> matrix(1, Math.tan(Math.toRadians(v.length > 0 ? v[0] : 0)), 0, 1, 0, 0);
          };
      // 左から順に掛ける：result = result × step（SVG の書き順どおり、右の変換が先に効く）。
      result = step.multiply(result);
    }
    return result;
  }

  private static Matrix rotate(double[] v) {
    double angle = Math.toRadians(v.length > 0 ? v[0] : 0);
    double cos = Math.cos(angle);
    double sin = Math.sin(angle);
    Matrix rotation = matrix(cos, sin, -sin, cos, 0, 0);
    if (v.length < 3) {
      return rotation;
    }
    // 点 (cx, cy) を中心に回す：原点へ動かし、回し、戻す（行ベクトルの掛け算なので左から順に効く）。
    return matrix(1, 0, 0, 1, -v[1], -v[2]).multiply(rotation).multiply(matrix(1, 0, 0, 1, v[1], v[2]));
  }

  static Matrix matrix(double a, double b, double c, double d, double e, double f) {
    return new Matrix((float) a, (float) b, (float) c, (float) d, (float) e, (float) f);
  }

  /** パスの命令。type は M・L・C・Z のどれか（ほかの命令はこの4つに直す）。 */
  record Segment(char type, double[] points) {}

  /**
   * パスのデータ（d 属性）を、移動・直線・3次ベジェ曲線・閉じるの命令に直す。
   * 誤り（数が足りない・読めない数・旗が 0 か 1 でないなど）があれば、SVG の仕様のとおり、誤りの手前までの命令を返す。
   */
  static List<Segment> path(String data) {
    List<Segment> segments = new ArrayList<>();
    if (data == null) {
      return segments;
    }
    try {
      read(new PathReader(data), segments);
    } catch (IllegalArgumentException error) {
      // 誤りの手前まで（segments に読み終えた命令だけが入っている）を描く。
    }
    return segments;
  }

  private static void read(PathReader reader, List<Segment> segments) {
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
          for (Segment segment : arc(x, y, rx, ry, rotation, large, sweep, nx, ny)) {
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
      if (!isUsable(value)) {
        throw new IllegalArgumentException("パスの座標が大きすぎます");
      }
    }
    segments.add(segment);
  }

  private static Segment quadratic(double x0, double y0, double qx, double qy, double x, double y) {
    return new Segment(
        'C', new double[] {x0 + 2.0 / 3 * (qx - x0), y0 + 2.0 / 3 * (qy - y0), x + 2.0 / 3 * (qx - x), y + 2.0 / 3 * (qy - y), x, y});
  }

  /** 楕円の弧を3次ベジェ曲線に直す（SVG 仕様の付録 F.6 の手順）。 */
  private static List<Segment> arc(
      double x0, double y0, double rx, double ry, double angleDeg, boolean large, boolean sweep, double x, double y) {
    List<Segment> result = new ArrayList<>();
    if (rx == 0 || ry == 0 || (x0 == x && y0 == y)) {
      result.add(new Segment('L', new double[] {x, y}));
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
      result.add(new Segment('L', new double[] {x, y}));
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
          new Segment(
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

  /** パスのデータを1つずつ読む。 */
  private static final class PathReader {

    private final String text;
    private int position;

    PathReader(String text) {
      this.text = text;
    }

    boolean hasMore() {
      skipSeparators();
      return position < text.length();
    }

    boolean atCommand() {
      skipSeparators();
      return position < text.length() && Character.isLetter(text.charAt(position)) && "eE".indexOf(text.charAt(position)) < 0;
    }

    char command() {
      return text.charAt(position++);
    }

    double number() {
      skipSeparators();
      Matcher matcher = NUMBER.matcher(text);
      if (!matcher.find(position) || matcher.start() != position) {
        throw new IllegalArgumentException("パスの数を読めません：" + text.substring(position, Math.min(position + 10, text.length())));
      }
      double value = parse(matcher.group());
      if (!isUsable(value)) {
        throw new IllegalArgumentException("パスの数が大きすぎます：" + matcher.group());
      }
      position = matcher.end();
      return value;
    }

    /** 弧の旗（0 か 1）。区切りなしで続けて書かれることがある。0・1 以外や、旗がないまま終わるのは誤り。 */
    boolean flag() {
      skipSeparators();
      if (position >= text.length() || (text.charAt(position) != '0' && text.charAt(position) != '1')) {
        throw new IllegalArgumentException("弧の旗を読めません");
      }
      return text.charAt(position++) == '1';
    }

    private void skipSeparators() {
      while (position < text.length() && (Character.isWhitespace(text.charAt(position)) || text.charAt(position) == ',')) {
        position++;
      }
    }
  }
}
