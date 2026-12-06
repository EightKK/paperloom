package dev.paperloom.pdf.validation;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.JsonObject;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 帳票定義と印字データを、帳票定義の形式（formatVersion 1）の規則で検証する。問題は、形式で決まった
 * コード（schema.invalid・layout.out_of_bounds など）と、問題の場所（JSON Pointer）で返す。
 *
 * <pre>{@code
 * List<Issue> issues = PaperloomValidator.validateDefinition(definition);
 * if (PaperloomValidator.hasErrors(issues)) { ... }
 * }</pre>
 */
public final class PaperloomValidator {

  private static final Map<String, String> TYPE_NAMES =
      Map.of("string", "文字列", "number", "数値", "date", "YYYY-MM-DD 形式の日付の文字列");

  private PaperloomValidator() {}

  /**
   * 帳票定義を検証する。派生定義（extends）は、基の定義と重ねた後のものを渡す（DefinitionLoader が重ねる）。
   * 形（スキーマ）に合わなければ形の問題だけを返し、合えば意味の規則も確かめる。
   */
  public static List<Issue> validateDefinition(FormDefinition definition) {
    List<Issue> issues = new ArrayList<>(definition.resolveIssues());
    issues.addAll(validateDefinition(definition.json()));
    return issues;
  }

  public static List<Issue> validateDefinition(JsonObject definition) {
    return validateDefinitionJson(definition.asMap());
  }

  /**
   * JSON を読み込んだままの値（オブジェクトでなくてもよい）を、帳票定義として検証する。core の validateDefinition と同じ順で確かめる：
   * 入れ子の深さ（深すぎれば schema.invalid を1件だけ返す）、派生定義でないこと（reference.extends_unresolved）、
   * 形（スキーマ）、意味の規則。
   */
  public static List<Issue> validateDefinitionJson(Object definition) {
    Issue tooDeep = NestingDepth.findTooDeep(definition);
    if (tooDeep != null) {
      return List.of(tooDeep);
    }
    if (isVariant(definition)) {
      // 派生定義は基の定義を読み込まないと検証できない。そのまま渡されたときは、使う方法を案内する（core と同じ）。
      return List.of(
          Issue.error(
              "reference.extends_unresolved",
              "/extends",
              "extends を使う派生定義です。DefinitionLoader で基の帳票定義と重ねてから検証してください"));
    }
    List<Issue> schema = SchemaValidator.of("form-definition.schema.json", "schema.invalid").validate(definition);
    if (!schema.isEmpty()) {
      return schema;
    }
    JsonObject root = JsonObject.of(definition);
    List<ComponentVisit> visits = ComponentVisit.walk(root);
    List<Issue> issues = new ArrayList<>();
    issues.addAll(PaperRule.check(root));
    issues.addAll(InputsRule.check(root));
    issues.addAll(LayoutRules.check(root, visits));
    issues.addAll(ReferenceRules.check(root, visits));
    return issues;
  }

  /**
   * 派生定義（extends を書いた定義）か。extends が null でも派生定義として扱う（core の isVariantInput と同じく、
   * 項目があるかで決める。null の extends は派生定義の形の誤りとして知らせる）。
   */
  public static boolean isVariant(Object json) {
    return json instanceof Map<?, ?> map && map.containsKey("extends");
  }

  /** 派生定義（extends を書いた定義）そのものの形を確かめる。入れ子が深すぎれば、その問題を1件だけ返す。 */
  public static List<Issue> validateVariant(JsonObject variant) {
    Issue tooDeep = NestingDepth.findTooDeep(variant.asMap());
    if (tooDeep != null) {
      return List.of(tooDeep);
    }
    return SchemaValidator.of("form-variant.schema.json", "schema.invalid").validate(variant.asMap());
  }

  /**
   * 印字データを、帳票定義の inputs に照らして検証する。場所（path）は /件の番号/values/項目 の形。
   */
  public static List<Issue> validateRecords(FormDefinition definition, List<FormData> records) {
    RecordContent content = new RecordContent(definition);
    List<Issue> issues = new ArrayList<>();
    for (int index = 0; index < records.size(); index++) {
      issues.addAll(validateRecord(definition, content, rawOf(records.get(index)), "/" + index));
    }
    return issues;
  }

  /**
   * JSON を読み込んだままの印字データ（配列か、1件のオブジェクト）を検証する。core の validateRecords と同じ結果になる。
   * 形の誤り（明細が配列でない、仕様にない項目があるなど）も、FormData にする前に場所付きの問題として返す。
   * 場所は、配列なら /件の番号/values/項目、1件のオブジェクトなら /values/項目 の形。
   */
  public static List<Issue> validateRecordsJson(FormDefinition definition, Object json) {
    RecordContent content = new RecordContent(definition);
    if (!(json instanceof List<?> items)) {
      return validateRecord(definition, content, json, "");
    }
    List<Issue> issues = new ArrayList<>();
    for (int index = 0; index < items.size(); index++) {
      issues.addAll(validateRecord(definition, content, items.get(index), "/" + index));
    }
    return issues;
  }

  /**
   * 印字データの形だけを確かめる（帳票定義の inputs には照らさない）。FormData を作る前に使う。
   * 場所の付け方は {@link #validateRecordsJson} と同じ。
   */
  public static List<Issue> validateRecordsShape(Object json) {
    if (!(json instanceof List<?> items)) {
      return validateShape(json, "");
    }
    List<Issue> issues = new ArrayList<>();
    for (int index = 0; index < items.size(); index++) {
      issues.addAll(validateShape(items.get(index), "/" + index));
    }
    return issues;
  }

  public static boolean hasErrors(List<Issue> issues) {
    return issues.stream().anyMatch(Issue::isError);
  }

  private static Map<String, Object> rawOf(FormData data) {
    Map<String, Object> raw = new LinkedHashMap<>();
    raw.put("values", data.values());
    raw.put("lists", data.lists());
    return raw;
  }

  private static List<Issue> validateShape(Object raw, String basePath) {
    return SchemaValidator.of("form-data.schema.json", "data.invalid").validate(raw).stream()
        .map(issue -> new Issue(issue.severity(), issue.code(), basePath + issue.path(), issue.message()))
        .toList();
  }

  private static List<Issue> validateRecord(
      FormDefinition definition, RecordContent content, Object raw, String basePath) {
    List<Issue> schema = validateShape(raw, basePath);
    if (!schema.isEmpty()) {
      return schema;
    }
    FormData data = FormData.from(JsonObject.of(raw));
    JsonObject inputs = definition.json().object("inputs");
    List<Issue> issues = new ArrayList<>();
    issues.addAll(fields(inputs.optionalObject("values").orElse(JsonObject.empty()), data.values(), basePath + "/values"));
    JsonObject specs = inputs.optionalObject("lists").orElse(JsonObject.empty());
    for (String name : data.lists().keySet()) {
      if (!specs.has(name)) {
        issues.add(
            Issue.warning(
                "data.unknown_list", JsonPointer.append(basePath + "/lists", name), "一覧「" + name + "」は帳票の inputs にありません"));
      }
    }
    for (String name : specs.asMap().keySet()) {
      JsonObject fields = specs.object(name).object("fields");
      List<Map<String, Object>> rows = data.lists().getOrDefault(name, List.of());
      if (specs.object(name).has("maxRows") && rows.size() > specs.object(name).integer("maxRows", Integer.MAX_VALUE)) {
        int maxRows = specs.object(name).integer("maxRows", Integer.MAX_VALUE);
        issues.add(
            Issue.error(
                "data.too_many_rows",
                JsonPointer.append(basePath + "/lists", name),
                "行が多すぎます（" + rows.size() + " 行。上限は " + maxRows + " 行）"));
      }
      for (int index = 0; index < rows.size(); index++) {
        issues.addAll(fields(fields, rows.get(index), JsonPointer.append(JsonPointer.append(basePath + "/lists", name), index)));
      }
    }
    issues.addAll(content.check(data, basePath));
    return issues;
  }

  private static List<Issue> fields(JsonObject specs, Map<String, Object> values, String basePath) {
    List<Issue> issues = new ArrayList<>();
    for (String key : values.keySet()) {
      if (!specs.has(key)) {
        // 項目名は印字データのキーで、/ や ~ も書けるので、JSON Pointer の規則で場所に書く（core と同じ）。
        issues.add(
            Issue.warning("data.unknown_field", JsonPointer.append(basePath, key), "項目「" + key + "」は帳票の inputs にありません"));
      }
    }
    for (String key : specs.asMap().keySet()) {
      JsonObject spec = specs.object(key);
      Object value = values.get(key);
      String name = spec.has("label") ? spec.string("label") + "（" + key + "）" : key;
      String path = JsonPointer.append(basePath, key);
      if (value == null || "".equals(value)) {
        if (spec.bool("required", false)) {
          issues.add(Issue.error("data.missing_required", path, "必須の項目「" + name + "」に値がありません"));
        }
      } else if (!matchesType(value, spec.string("type"))) {
        issues.add(
            Issue.error(
                "data.type_mismatch",
                path,
                "項目「" + name + "」には" + TYPE_NAMES.get(spec.string("type")) + "を指定してください（値：" + describe(value) + "）"));
      } else {
        limits(spec, value, path, name, issues);
      }
    }
    return issues;
  }

  /** inputs の上限・下限（文字数・数値の範囲）。型が合っている値だけを確かめる（core と同じ）。 */
  private static void limits(JsonObject spec, Object value, String path, String name, List<Issue> issues) {
    if (value instanceof String text && spec.has("maxLength")) {
      int length = text.codePointCount(0, text.length());
      int maxLength = spec.integer("maxLength", Integer.MAX_VALUE);
      if (length > maxLength) {
        issues.add(
            Issue.error("data.too_long", path, "項目「" + name + "」が長すぎます（" + length + " 文字。上限は " + maxLength + " 文字）"));
      }
      return;
    }
    if (value instanceof Number number) {
      double amount = number.doubleValue();
      boolean below = spec.has("min") && amount < spec.number("min");
      boolean above = spec.has("max") && amount > spec.number("max");
      if (below || above) {
        issues.add(
            Issue.error(
                "data.out_of_range",
                path,
                "項目「" + name + "」の値 " + describe(value) + " が範囲（" + bound(spec, "min") + "〜" + bound(spec, "max") + "）の外です"));
      }
    }
  }

  private static String bound(JsonObject spec, String key) {
    return spec.has(key) ? dev.paperloom.pdf.values.ScalarValues.toJsString(spec.raw(key)) : "";
  }

  private static boolean matchesType(Object value, String type) {
    return switch (type) {
      case "string" -> value instanceof String;
      case "number" -> value instanceof Number number && Double.isFinite(number.doubleValue());
      case "date" -> value instanceof String text && isIsoDate(text);
      default -> true;
    };
  }

  private static boolean isIsoDate(String text) {
    if (!text.matches("\\d{4}-\\d{2}-\\d{2}")) {
      return false;
    }
    try {
      LocalDate.parse(text);
      return true;
    } catch (DateTimeParseException error) {
      return false;
    }
  }

  private static String describe(Object value) {
    return value instanceof String text ? "\"" + text + "\"" : String.valueOf(value);
  }
}
