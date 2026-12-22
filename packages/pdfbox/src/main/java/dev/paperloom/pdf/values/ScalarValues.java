package dev.paperloom.pdf.values;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/**
 * 印字データの値（String・Number・Boolean・null）を文字や数にする。
 */
public final class ScalarValues {

  /** 小数点の位置（n）がこれ以下なら、指数の形にしない（1e21 未満。ECMAScript の Number::toString と同じ）。 */
  private static final int MAX_PLAIN_EXPONENT = 21;

  /** 小数点の位置（n）がこれより大きければ、指数の形にしない（1e-6 以上。ECMAScript の Number::toString と同じ）。 */
  private static final int MIN_PLAIN_EXPONENT = -6;

  /**
   * 数として読む文字列（\d は ASCII の数字だけに合う）。整数部と小数部の桁は、間に必ず小数点を挟む形で書く
   * （続けて書くと、長い数字の列が合わないときに桁の数の2乗の時間がかかる）。
   */
  private static final Pattern DECIMAL_TEXT =
      Pattern.compile("[ \\t\\r\\n]*[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?[ \\t\\r\\n]*");

  private ScalarValues() {}

  /** 空（null か空文字）かどうか。 */
  public static boolean isEmpty(Object value) {
    return value == null || "".equals(value);
  }

  /** 値を文字にする。null は空文字（JavaScript の value === null ? '' : String(value) と同じ）。 */
  public static String toStringOrEmpty(Object value) {
    return value == null ? "" : toJsString(value);
  }

  /** 値を文字にする。数は余分な 0 を付けない（1.0 は "1"、0.5 は "0.5"）。 */
  public static String toJsString(Object value) {
    if (value == null) {
      return "null";
    }
    if (value instanceof Number number) {
      return numberToString(number);
    }
    return String.valueOf(value);
  }

  /**
   * 数を、小数点以下 fractionDigits 桁の文字にする（JavaScript の Number.prototype.toFixed と同じ）。
   * 倍精度の数そのもの（2.45 は 2.4500000000000001776…）を丸め、ちょうど中間なら大きいほうにする。
   * String.format の %.1f は既定のロケールの小数点（ドイツ語なら「,」）を使うので、メッセージには使わない。
   */
  public static String toFixed(double value, int fractionDigits) {
    if (!Double.isFinite(value) || Math.abs(value) >= Math.pow(10, MAX_PLAIN_EXPONENT)) {
      return numberToString(value);
    }
    if (value < 0) {
      return "-" + toFixed(-value, fractionDigits);
    }
    return new BigDecimal(value).setScale(fractionDigits, RoundingMode.HALF_UP).toPlainString();
  }

  /** 有限の数かどうか。 */
  public static boolean isFiniteNumber(Object value) {
    return value instanceof Number number && Double.isFinite(number.doubleValue());
  }

  /**
   * 値を数として読む。読めないときは NaN。文字列は、前後の半角の空白・タブ・改行と、10進の表記（符号・小数点・指数）
   * だけを数として読む。Double.parseDouble の 12f・16進の浮動小数や、JavaScript の 0x・0b のように、
   * 実装ごとに読み方が違う表記を数にしないため（core の format-value.ts と同じ規則）。
   */
  public static double toNumber(Object value) {
    if (value instanceof Number number) {
      return number.doubleValue();
    }
    if (value instanceof String text && DECIMAL_TEXT.matcher(text).matches()) {
      return Double.parseDouble(text.strip());
    }
    return Double.NaN;
  }

  /** 数を、小数の誤差を持ち込まない10進の値にする。 */
  public static BigDecimal toDecimal(Number number) {
    if (number instanceof BigDecimal decimal) {
      return decimal;
    }
    if (number instanceof Integer || number instanceof Long || number instanceof Short) {
      return BigDecimal.valueOf(number.longValue());
    }
    return BigDecimal.valueOf(number.doubleValue());
  }

  /**
   * 10進の値に最も近い double にする（合計を1回だけ丸める。core の values/decimal-sum.ts の decimalToNumber と同じ）。
   * Double.parseDouble は桁数によらず IEEE 754 の最近接（偶数への）丸めをするので、JavaScript の Number と同じ数になる。
   */
  public static double toNearestDouble(BigDecimal decimal) {
    return Double.parseDouble(decimal.toString());
  }

  /**
   * 数を JavaScript の String(number)（Number.prototype.toString）と同じ文字にする（core は書式を付けない値をこれで描く）。
   * 値は JavaScript と同じく倍精度の数として扱う（2^53 を超える整数は、JSON.parse と同じく最も近い倍精度の数になる）。
   * 桁は、その数に戻る最も短い10進の数字の並びにし、1e21 以上と 1e-6 未満は指数の形（1e+21・1.5e-7）にする。
   */
  private static String numberToString(Number number) {
    double value = number.doubleValue();
    if (Double.isNaN(value)) {
      return "NaN";
    }
    if (Double.isInfinite(value)) {
      return value > 0 ? "Infinity" : "-Infinity";
    }
    if (value == 0) {
      // -0 も "0"（JavaScript と同じ）。
      return "0";
    }
    String sign = value < 0 ? "-" : "";
    BigDecimal shortest = shortestDecimal(Math.abs(value));
    String digits = shortest.unscaledValue().toString();
    // 値 = digits × 10^(n - k)。k は桁の数、n は小数点の位置（ECMAScript の Number::toString の n・k）。
    int k = digits.length();
    int n = k - shortest.scale();
    return sign + layoutDigits(digits, k, n);
  }

  /** ECMAScript の Number::toString の規則で、桁の並びに小数点・0・指数を付ける。 */
  private static String layoutDigits(String digits, int k, int n) {
    if (k <= n && n <= MAX_PLAIN_EXPONENT) {
      return digits + "0".repeat(n - k);
    }
    if (0 < n && n <= MAX_PLAIN_EXPONENT) {
      return digits.substring(0, n) + "." + digits.substring(n);
    }
    if (MIN_PLAIN_EXPONENT < n && n <= 0) {
      return "0." + "0".repeat(-n) + digits;
    }
    int exponent = n - 1;
    String exponentText = (exponent < 0 ? "-" : "+") + Math.abs(exponent);
    return k == 1 ? digits + "e" + exponentText : digits.charAt(0) + "." + digits.substring(1) + "e" + exponentText;
  }

  /**
   * その数に戻る最も短い10進の数（同じ桁数で複数あれば最も近いもの）。Double.toString（JDK 19 以降）はこの規則で
   * 桁を選ぶが、1桁で表せるときも2桁の候補から近いほうを選ぶ（Double.MIN_VALUE は 4.9E-324、JavaScript は 5e-324）。
   * そこで2桁になったときだけ、1桁で戻るものがあるかを確かめる。
   */
  private static BigDecimal shortestDecimal(double magnitude) {
    BigDecimal decimal = new BigDecimal(Double.toString(magnitude)).stripTrailingZeros();
    if (decimal.precision() != 2) {
      return decimal;
    }
    BigDecimal exact = new BigDecimal(magnitude);
    BigDecimal best = null;
    for (RoundingMode mode : new RoundingMode[] {RoundingMode.FLOOR, RoundingMode.CEILING}) {
      BigDecimal candidate = exact.round(new MathContext(1, mode));
      if (Double.parseDouble(candidate.toString()) != magnitude) {
        continue;
      }
      if (best == null || isCloser(candidate, best, exact)) {
        best = candidate;
      }
    }
    return best == null ? decimal : best.stripTrailingZeros();
  }

  /** candidate のほうが exact に近いか。同じ近さなら、末尾の桁が偶数のほうを選ぶ（ECMAScript の規則）。 */
  private static boolean isCloser(BigDecimal candidate, BigDecimal current, BigDecimal exact) {
    int order = candidate.subtract(exact).abs().compareTo(current.subtract(exact).abs());
    if (order != 0) {
      return order < 0;
    }
    return !candidate.unscaledValue().testBit(0);
  }
}
