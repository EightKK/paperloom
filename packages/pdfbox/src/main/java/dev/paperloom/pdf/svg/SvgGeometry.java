package dev.paperloom.pdf.svg;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.util.Matrix;

/** SVG の長さ・数の並び・変換（transform）を読む。パス（d）は {@link SvgPath}。 */
final class SvgGeometry {

  /**
   * 数の書き方（CSS と SVG の数）。数字の並びは後戻りしない書き方（++）にする。後戻りすると、数の後に余分な字の
   * 付いた長い並びで、長さの2乗の時間がかかる。
   */
  static final Pattern NUMBER = Pattern.compile("[+-]?(?:\\d++(?:\\.\\d*+)?|\\.\\d++)(?:[eE][+-]?\\d++)?");
  private static final Pattern TRANSFORM = Pattern.compile("(matrix|translate|scale|rotate|skewX|skewY)\\s*\\(([^()]*)\\)");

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
}
