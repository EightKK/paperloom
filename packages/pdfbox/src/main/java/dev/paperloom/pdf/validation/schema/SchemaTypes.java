package dev.paperloom.pdf.validation.schema;

import dev.paperloom.pdf.values.ScalarValues;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** JSON Schema の型と値の比べ方と、問題の文での型と値の書き表し方（{@link SchemaValidator} の一部）。 */
final class SchemaTypes {

  /** 書かれていた値を問題の文に入れるときの、文字の長さの上限（core の schema-issues.ts と同じ）。 */
  private static final int MAX_DESCRIBED_LENGTH = 30;

  private SchemaTypes() {}

  /** 値が JSON Schema の型（type。配列ならどれか）に合うか。 */
  @SuppressWarnings("unchecked")
  static boolean matchesType(Object type, Object value) {
    if (type instanceof List<?> types) {
      return ((List<Object>) types).stream().anyMatch(item -> matchesType(item, value));
    }
    return switch ((String) type) {
      case "string" -> value instanceof String;
      case "number" -> value instanceof Number number && Double.isFinite(number.doubleValue());
      case "integer" -> value instanceof Number number && number.doubleValue() == Math.rint(number.doubleValue());
      case "boolean" -> value instanceof Boolean;
      case "object" -> value instanceof Map;
      case "array" -> value instanceof List;
      case "null" -> value == null;
      default -> true;
    };
  }

  /** 型の名前（問題の文で使う）。 */
  @SuppressWarnings("unchecked")
  static String typeName(Object type) {
    if (type instanceof List<?> types) {
      return ((List<Object>) types).stream().map(SchemaTypes::typeName).collect(Collectors.joining("か"));
    }
    return switch ((String) type) {
      case "string" -> "文字列";
      case "number" -> "数値";
      case "integer" -> "整数";
      case "boolean" -> "true か false";
      case "object" -> "オブジェクト（{ }）";
      case "array" -> "配列（[ ]）";
      case "null" -> "null";
      default -> String.valueOf(type);
    };
  }

  /** 書かれていた値の書き表し方（問題の文で使う。長い文字列は切る）。 */
  static String describe(Object value) {
    if (value == null) {
      return "null";
    }
    if (value instanceof String text) {
      return "文字列「" + shortened(text) + "」";
    }
    if (value instanceof Number number) {
      return "数値 " + format(number.doubleValue());
    }
    if (value instanceof Boolean) {
      return "真偽値 " + value;
    }
    if (value instanceof List) {
      return "配列";
    }
    return "オブジェクト";
  }

  /** 長い文字列を切る。𠮷 のような文字の途中で切って片割れを残さないよう、コードポイントで数える。 */
  private static String shortened(String text) {
    return text.codePointCount(0, text.length()) > MAX_DESCRIBED_LENGTH
        ? text.substring(0, text.offsetByCodePoints(0, MAX_DESCRIBED_LENGTH)) + "…"
        : text;
  }

  /** const・enum の値と同じか。数は値で比べる（1 と 1.0 を同じにする）。 */
  static boolean sameValue(Object expected, Object actual) {
    if (expected instanceof Number a && actual instanceof Number b) {
      return a.doubleValue() == b.doubleValue();
    }
    return expected == null ? actual == null : expected.equals(actual);
  }

  /** 数の書き方（core の文と同じく、JavaScript の String(number) の形）。 */
  static String format(Number number) {
    return ScalarValues.toJsString(number);
  }
}
