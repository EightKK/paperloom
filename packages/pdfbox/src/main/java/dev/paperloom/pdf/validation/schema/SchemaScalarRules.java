package dev.paperloom.pdf.validation.schema;

import dev.paperloom.pdf.validation.Issue;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** JSON Schema の数と文字列の制約を確かめる（{@link SchemaValidator} の一部）。 */
final class SchemaScalarRules {

  private static final Map<String, Pattern> PATTERNS = new ConcurrentHashMap<>();

  private SchemaScalarRules() {}

  /** 数の範囲（minimum・exclusiveMinimum・maximum・exclusiveMaximum）。 */
  static void checkNumber(Map<String, Object> schema, double value, String path, String code, List<Issue> issues) {
    if (schema.get("minimum") instanceof Number minimum && value < minimum.doubleValue()) {
      issues.add(Issue.error(code, path, SchemaTypes.format(minimum) + " 以上にしてください（" + SchemaTypes.format(value) + " が書かれています）"));
    }
    if (schema.get("exclusiveMinimum") instanceof Number minimum && value <= minimum.doubleValue()) {
      issues.add(Issue.error(code, path, SchemaTypes.format(minimum) + " より大きくしてください（" + SchemaTypes.format(value) + " が書かれています）"));
    }
    if (schema.get("maximum") instanceof Number maximum && value > maximum.doubleValue()) {
      issues.add(Issue.error(code, path, SchemaTypes.format(maximum) + " 以下にしてください（" + SchemaTypes.format(value) + " が書かれています）"));
    }
    if (schema.get("exclusiveMaximum") instanceof Number maximum && value >= maximum.doubleValue()) {
      issues.add(Issue.error(code, path, SchemaTypes.format(maximum) + " より小さくしてください（" + SchemaTypes.format(value) + " が書かれています）"));
    }
  }

  /** 文字数（コードポイントで数える）と pattern。両方に合わない値も1件だけ知らせる（core と同じ）。 */
  static void checkString(Map<String, Object> schema, String value, String path, String code, List<Issue> issues) {
    int length = value.codePointCount(0, value.length());
    if (schema.get("minLength") instanceof Number minimum && length < minimum.intValue()) {
      issues.add(Issue.error(code, path, minimum.intValue() + " 文字以上にしてください"));
      return;
    }
    if (schema.get("maxLength") instanceof Number maximum && length > maximum.intValue()) {
      issues.add(Issue.error(code, path, maximum.intValue() + " 文字以下にしてください"));
      return;
    }
    if (schema.get("pattern") instanceof String pattern && !pattern(pattern).matcher(value).find()) {
      String hint = schema.get("description") instanceof String description ? "：" + description : "";
      issues.add(Issue.error(code, path, "書き方が正しくありません" + hint + "（「" + value + "」が書かれています）"));
    }
  }

  /** pattern を Java の正規表現にする（ECMAScript の書き方を直して、一度作ったものを使い回す）。 */
  static Pattern pattern(String pattern) {
    return PATTERNS.computeIfAbsent(pattern, EcmaPatterns::compile);
  }
}
