package dev.paperloom.pdf.validation;

import dev.paperloom.pdf.json.Json;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 帳票定義の形（JSON Schema）を確かめる。帳票定義の形式の JSON Schema を同梱して使う。
 *
 * <p>スキーマで使っている語だけを扱う：type・properties・required・additionalProperties・propertyNames・
 * items・minItems・maxItems・enum・const・minimum・maximum・exclusiveMinimum・minLength・maxLength・
 * pattern・anyOf・oneOf・$ref。
 *
 * <p>部品のように type などの値で形が決まる組み合わせ（oneOf）は、その値に合う形だけで確かめ、
 * 分かりやすい問題を返す。
 */
final class SchemaValidator {

  private static final Map<String, SchemaValidator> CACHE = new ConcurrentHashMap<>();
  private static final Map<String, Pattern> PATTERNS = new ConcurrentHashMap<>();

  private final Map<String, Object> root;
  private final String code;

  private SchemaValidator(Map<String, Object> root, String code) {
    this.root = root;
    this.code = code;
  }

  /**
   * 同梱のスキーマ。
   *
   * @param resource スキーマのファイル名（form-definition.schema.json など）
   * @param code 問題のコード（schema.invalid・data.invalid）
   */
  static SchemaValidator of(String resource, String code) {
    return CACHE.computeIfAbsent(resource + "|" + code, key -> new SchemaValidator(load(resource), code));
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> load(String resource) {
    try (InputStream input = SchemaValidator.class.getResourceAsStream(resource)) {
      if (input == null) {
        throw new IllegalStateException("スキーマ " + resource + " がありません");
      }
      return (Map<String, Object>) Json.parse(new String(input.readAllBytes(), StandardCharsets.UTF_8));
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  List<Issue> validate(Object instance) {
    List<Issue> issues = new ArrayList<>();
    check(root, instance, "", issues);
    return issues;
  }

  @SuppressWarnings("unchecked")
  private void check(Map<String, Object> schema, Object value, String path, List<Issue> issues) {
    if (schema.containsKey("$ref")) {
      check(resolve((String) schema.get("$ref")), value, path, issues);
      return;
    }
    if (schema.containsKey("oneOf") || schema.containsKey("anyOf")) {
      List<Object> branches = (List<Object>) schema.getOrDefault("oneOf", schema.get("anyOf"));
      checkUnion(branches, value, path, issues);
      return;
    }
    if (schema.containsKey("type") && !matchesType(schema.get("type"), value)) {
      issues.add(Issue.error(code, path, typeName(schema.get("type")) + "を指定してください（" + describe(value) + " が書かれています）"));
      return;
    }
    if (schema.containsKey("const") && !sameValue(schema.get("const"), value)) {
      issues.add(Issue.error(code, path, "「" + schema.get("const") + "」にしてください"));
      return;
    }
    if (schema.containsKey("enum") && ((List<Object>) schema.get("enum")).stream().noneMatch(item -> sameValue(item, value))) {
      String options = ((List<Object>) schema.get("enum")).stream().map(String::valueOf).collect(Collectors.joining("・"));
      issues.add(Issue.error(code, path, "次のどれかにしてください：" + options + "（" + describe(value) + " が書かれています）"));
      return;
    }
    if (value instanceof Number number) {
      checkNumber(schema, number.doubleValue(), path, issues);
    } else if (value instanceof String text) {
      checkString(schema, text, path, issues);
    } else if (value instanceof List<?> list) {
      checkArray(schema, (List<Object>) list, path, issues);
    } else if (value instanceof Map<?, ?> map) {
      checkObject(schema, (Map<String, Object>) map, path, issues);
    }
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> resolve(String reference) {
    if (!reference.startsWith("#/$defs/")) {
      throw new IllegalStateException("扱えない参照です：" + reference);
    }
    return (Map<String, Object>) ((Map<String, Object>) root.get("$defs")).get(reference.substring("#/$defs/".length()));
  }

  /**
   * 組み合わせ（oneOf・anyOf）。値で形が決まる組み合わせ（判別子）なら、その形だけで確かめる。
   * それ以外は、どれか1つに合えばよい。どれにも合わなければ、問題の最も少ない形の問題を返す。
   */
  @SuppressWarnings("unchecked")
  private void checkUnion(List<Object> branches, Object value, String path, List<Issue> issues) {
    List<Map<String, Object>> resolved = new ArrayList<>();
    for (Object branch : branches) {
      Map<String, Object> schema = (Map<String, Object>) branch;
      resolved.add(schema.containsKey("$ref") ? resolve((String) schema.get("$ref")) : schema);
    }
    String discriminator = discriminatorOf(resolved);
    if (discriminator != null && value instanceof Map<?, ?> map) {
      Object tag = map.get(discriminator);
      for (Map<String, Object> branch : resolved) {
        if (sameValue(constOf(branch, discriminator), tag)) {
          check(branch, value, path, issues);
          return;
        }
      }
      String options =
          resolved.stream().map(branch -> String.valueOf(constOf(branch, discriminator))).collect(Collectors.joining("、"));
      issues.add(Issue.error(code, JsonPointer.append(path, discriminator), discriminator + " には " + options + " のいずれかを指定してください"));
      return;
    }
    List<Issue> best = null;
    for (Map<String, Object> branch : resolved) {
      if (branch.containsKey("type") && !matchesType(branch.get("type"), value)) {
        continue;
      }
      List<Issue> attempt = new ArrayList<>();
      check(branch, value, path, attempt);
      if (attempt.isEmpty()) {
        return;
      }
      if (best == null || attempt.size() < best.size()) {
        best = attempt;
      }
    }
    if (best != null) {
      issues.addAll(best);
      return;
    }
    String types =
        resolved.stream()
            .map(branch -> branch.containsKey("type") ? typeName(branch.get("type")) : "値")
            .distinct()
            .collect(Collectors.joining("か"));
    issues.add(Issue.error(code, path, types + "を指定してください（" + describe(value) + " が書かれています）"));
  }

  /** すべての形が同じ項目に const を持つなら、その項目の名前（部品の type、ページ分けの mode）。 */
  @SuppressWarnings("unchecked")
  private static String discriminatorOf(List<Map<String, Object>> branches) {
    if (branches.size() < 2 || !(branches.get(0).get("properties") instanceof Map<?, ?> first)) {
      return null;
    }
    for (Object key : first.keySet()) {
      boolean everywhere =
          branches.stream().allMatch(branch -> constOf(branch, (String) key) != null);
      if (everywhere) {
        return (String) key;
      }
    }
    return null;
  }

  @SuppressWarnings("unchecked")
  private static Object constOf(Map<String, Object> branch, String key) {
    if (!(branch.get("properties") instanceof Map<?, ?> properties)) {
      return null;
    }
    Object property = properties.get(key);
    return property instanceof Map<?, ?> map ? ((Map<String, Object>) map).get("const") : null;
  }

  private void checkNumber(Map<String, Object> schema, double value, String path, List<Issue> issues) {
    if (schema.get("minimum") instanceof Number minimum && value < minimum.doubleValue()) {
      issues.add(Issue.error(code, path, format(minimum) + " 以上にしてください（" + format(value) + " が書かれています）"));
    }
    if (schema.get("exclusiveMinimum") instanceof Number minimum && value <= minimum.doubleValue()) {
      issues.add(Issue.error(code, path, format(minimum) + " より大きくしてください（" + format(value) + " が書かれています）"));
    }
    if (schema.get("maximum") instanceof Number maximum && value > maximum.doubleValue()) {
      issues.add(Issue.error(code, path, format(maximum) + " 以下にしてください（" + format(value) + " が書かれています）"));
    }
    if (schema.get("exclusiveMaximum") instanceof Number maximum && value >= maximum.doubleValue()) {
      issues.add(Issue.error(code, path, format(maximum) + " より小さくしてください（" + format(value) + " が書かれています）"));
    }
  }

  private void checkString(Map<String, Object> schema, String value, String path, List<Issue> issues) {
    int length = value.codePointCount(0, value.length());
    if (schema.get("minLength") instanceof Number minimum && length < minimum.intValue()) {
      issues.add(Issue.error(code, path, minimum.intValue() + " 文字以上にしてください"));
    }
    if (schema.get("maxLength") instanceof Number maximum && length > maximum.intValue()) {
      issues.add(Issue.error(code, path, maximum.intValue() + " 文字以下にしてください"));
    }
    if (schema.get("pattern") instanceof String pattern && !patternOf(pattern).matcher(value).find()) {
      String hint = schema.get("description") instanceof String description ? "：" + description : "";
      issues.add(Issue.error(code, path, "書き方が正しくありません" + hint + "（「" + value + "」が書かれています）"));
    }
  }

  @SuppressWarnings("unchecked")
  private void checkArray(Map<String, Object> schema, List<Object> list, String path, List<Issue> issues) {
    if (schema.get("minItems") instanceof Number minimum && list.size() < minimum.intValue()) {
      issues.add(Issue.error(code, path, minimum.intValue() + " 個以上にしてください"));
    }
    if (schema.get("maxItems") instanceof Number maximum && list.size() > maximum.intValue()) {
      issues.add(Issue.error(code, path, maximum.intValue() + " 個以下にしてください"));
    }
    if (schema.get("items") instanceof Map<?, ?> items) {
      for (int index = 0; index < list.size(); index++) {
        check((Map<String, Object>) items, list.get(index), JsonPointer.append(path, index), issues);
      }
    }
  }

  @SuppressWarnings("unchecked")
  private void checkObject(Map<String, Object> schema, Map<String, Object> object, String path, List<Issue> issues) {
    Map<String, Object> properties =
        schema.get("properties") instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    if (schema.get("required") instanceof List<?> required) {
      for (Object key : required) {
        if (!object.containsKey((String) key)) {
          issues.add(Issue.error(code, JsonPointer.append(path, key), "必須の項目がありません：" + key));
        }
      }
    }
    Object additional = schema.get("additionalProperties");
    List<String> unknown = new ArrayList<>();
    for (Map.Entry<String, Object> entry : object.entrySet()) {
      String key = entry.getKey();
      String childPath = JsonPointer.append(path, key);
      if (schema.get("propertyNames") instanceof Map<?, ?> names
          && names.get("pattern") instanceof String pattern
          && !patternOf(pattern).matcher(key).find()) {
        issues.add(Issue.error(code, childPath, "名前は英字で始まり、英数字と _ だけを使ってください（「" + key + "」）"));
      }
      if (properties.containsKey(key)) {
        check((Map<String, Object>) properties.get(key), entry.getValue(), childPath, issues);
      } else if (additional instanceof Map<?, ?> additionalSchema) {
        check((Map<String, Object>) additionalSchema, entry.getValue(), childPath, issues);
      } else if (Boolean.FALSE.equals(additional)) {
        unknown.add(key);
      }
    }
    if (!unknown.isEmpty()) {
      issues.add(Issue.error(code, path, "仕様にない項目です：" + String.join("、", unknown)));
    }
  }

  @SuppressWarnings("unchecked")
  private static boolean matchesType(Object type, Object value) {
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

  @SuppressWarnings("unchecked")
  private static String typeName(Object type) {
    if (type instanceof List<?> types) {
      return ((List<Object>) types).stream().map(SchemaValidator::typeName).collect(Collectors.joining("か"));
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

  private static String describe(Object value) {
    if (value == null) {
      return "null";
    }
    if (value instanceof String text) {
      return "文字列「" + (text.length() > 30 ? text.substring(0, 30) + "…" : text) + "」";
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

  private static boolean sameValue(Object expected, Object actual) {
    if (expected instanceof Number a && actual instanceof Number b) {
      return a.doubleValue() == b.doubleValue();
    }
    return expected == null ? actual == null : expected.equals(actual);
  }

  private static String format(Number number) {
    double value = number.doubleValue();
    return value == Math.rint(value) && Math.abs(value) < 1e15 ? String.valueOf((long) value) : String.valueOf(value);
  }

  private static Pattern patternOf(String pattern) {
    return PATTERNS.computeIfAbsent(pattern, EcmaPatterns::compile);
  }
}
