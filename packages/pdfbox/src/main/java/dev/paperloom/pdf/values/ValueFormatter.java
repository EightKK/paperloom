package dev.paperloom.pdf.values;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * 値を、書式・前後の文言を付けた表示用の文字にする。core の values/format-value.ts と同じ規則（名前の書式の探し方は
 * values/resolve-format.ts と同じ）。
 */
public final class ValueFormatter {

  /** 書式で桁数を指定しないときに表示する、小数の最大桁数。 */
  private static final int MAX_DISPLAY_FRACTION_DIGITS = 6;

  private ValueFormatter() {}

  /**
   * 値を文字にする。値が空なら emptyText を返し、前後の文言は付けない。
   *
   * @param options format・prefix・suffix・emptyText を持つ部品（text 部品や表の列）
   * @param formats 帳票定義の formats。format に名前が書かれているときに使う
   */
  public static String format(Object value, JsonObject options, Map<String, JsonObject> formats) {
    if (ScalarValues.isEmpty(value)) {
      return options.string("emptyText", "");
    }
    String text = applyFormat(value, resolveFormat(options.raw("format"), formats));
    return options.string("prefix", "") + text + options.string("suffix", "");
  }

  /** 書式だけを当てる（表の列のバーコードの値に使う）。値が空なら空文字。 */
  public static String formatOnly(Object value, Object formatSpec, Map<String, JsonObject> formats) {
    if (ScalarValues.isEmpty(value)) {
      return "";
    }
    return applyFormat(value, resolveFormat(formatSpec, formats));
  }

  /** 部品の format を、名前の参照なら formats から探す。見つからなければ null。 */
  public static JsonObject resolveFormat(Object spec, Map<String, JsonObject> formats) {
    if (spec == null) {
      return null;
    }
    if (spec instanceof String name) {
      return formats.get(name);
    }
    return JsonObject.of(spec);
  }

  private static String applyFormat(Object value, JsonObject format) {
    if (format == null) {
      return ScalarValues.toJsString(value);
    }
    return switch (format.string("type")) {
      case "number" -> formatNumber(value, format);
      case "date" ->
          value instanceof String text ? DateFormatter.format(text, format) : ScalarValues.toJsString(value);
      case "text" -> formatText(ScalarValues.toJsString(value), format);
      case "map" -> formatMap(ScalarValues.toJsString(value), format);
      default -> ScalarValues.toJsString(value);
    };
  }

  /** Intl.NumberFormat('ja-JP') と同じく、四捨五入（0 から遠い方へ）して3桁ごとに区切る。 */
  private static String formatNumber(Object value, JsonObject format) {
    double number = ScalarValues.toNumber(value);
    if (value instanceof Boolean || !Double.isFinite(number)) {
      return ScalarValues.toJsString(value);
    }
    BigDecimal decimal =
        value instanceof Number source ? ScalarValues.toDecimal(source) : BigDecimal.valueOf(number);
    BigDecimal magnitude = rounded(decimal.abs(), format);
    String text = withGrouping(magnitude, format);
    boolean isNegative = number < 0 && magnitude.signum() != 0;
    return isNegative ? withNegativeSign(text, format.string("negative", Defaults.NUMBER_NEGATIVE)) : text;
  }

  private static BigDecimal rounded(BigDecimal magnitude, JsonObject format) {
    if (format.has("fractionDigits")) {
      return magnitude.setScale(format.integer("fractionDigits", 0), RoundingMode.HALF_UP);
    }
    BigDecimal limited = magnitude.setScale(MAX_DISPLAY_FRACTION_DIGITS, RoundingMode.HALF_UP);
    BigDecimal stripped = limited.stripTrailingZeros();
    return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
  }

  private static String withGrouping(BigDecimal magnitude, JsonObject format) {
    String plain = magnitude.toPlainString();
    int point = plain.indexOf('.');
    String integerPart = point < 0 ? plain : plain.substring(0, point);
    String fractionPart = point < 0 ? "" : plain.substring(point);
    int minDigits = format.integer("minIntegerDigits", 1);
    if (integerPart.length() < minDigits) {
      integerPart = "0".repeat(minDigits - integerPart.length()) + integerPart;
    }
    if (format.bool("grouping", Defaults.NUMBER_GROUPING)) {
      integerPart = grouped(integerPart);
    }
    return integerPart + fractionPart;
  }

  private static String grouped(String digits) {
    StringBuilder result = new StringBuilder();
    int firstGroup = digits.length() % 3 == 0 ? 3 : digits.length() % 3;
    result.append(digits, 0, firstGroup);
    for (int start = firstGroup; start < digits.length(); start += 3) {
      result.append(',').append(digits, start, start + 3);
    }
    return result.toString();
  }

  private static String withNegativeSign(String magnitude, String style) {
    return switch (style) {
      case "triangle" -> "△" + magnitude;
      case "blackTriangle" -> "▲" + magnitude;
      case "parentheses" -> "(" + magnitude + ")";
      default -> "-" + magnitude;
    };
  }

  private static String formatText(String value, JsonObject format) {
    if (!format.has("padStart")) {
      return value;
    }
    JsonObject pad = format.object("padStart");
    int length = pad.integer("length", 0);
    String fill = pad.string("char", Defaults.PAD_START_CHAR);
    // 長さは UTF-16 の単位で数える。
    int missing = length - value.length();
    return missing > 0 ? fill.repeat(missing) + value : value;
  }

  private static String formatMap(String value, JsonObject format) {
    Map<String, Object> entries = format.entries("entries");
    if (entries.containsKey(value)) {
      return String.valueOf(entries.get(value));
    }
    return format.string("fallback", value);
  }
}
