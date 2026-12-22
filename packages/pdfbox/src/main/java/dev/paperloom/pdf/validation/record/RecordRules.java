package dev.paperloom.pdf.validation.record;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.json.JsonText;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.JsonPointer;
import dev.paperloom.pdf.validation.rules.InputSpecs;
import dev.paperloom.pdf.validation.schema.SchemaValidator;
import dev.paperloom.pdf.values.DateFormatter;
import dev.paperloom.pdf.values.ScalarValues;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 印字データ1件を、帳票定義の inputs に照らして確かめる（core の validation/validate-data.ts・field-checks.ts と同じ規則・
 * 同じ順）。
 * 形（スキーマ）、values の項目、一覧の行の数と項目、描き方に照らした中身（{@link RecordContent}）の順に確かめる。
 */
public final class RecordRules {

  private static final Map<String, String> TYPE_NAMES =
      Map.of(
          "string", "文字列",
          "number", "数値",
          "date", "YYYY-MM-DD 形式の日付の文字列",
          "datetime", "YYYY-MM-DDTHH:mm か YYYY-MM-DDTHH:mm:ss 形式の日時の文字列（時差を付けない）",
          "time", "HH:mm か HH:mm:ss 形式の時刻の文字列");

  private RecordRules() {}

  /**
   * 印字データ1件の形だけを確かめる（帳票定義の inputs には照らさない）。
   *
   * @param basePath 問題の場所の前に付ける、その件の場所（配列なら /件の番号、1件のオブジェクトなら空）
   */
  public static List<Issue> shape(Object raw, String basePath) {
    return SchemaValidator.of("form-data.schema.json", "data.invalid").validate(raw).stream()
        .map(issue -> new Issue(issue.severity(), issue.code(), basePath + issue.path(), issue.message()))
        .toList();
  }

  /**
   * 印字データ1件を確かめる。形に合わなければ形の問題だけを返す。
   *
   * @param content 帳票定義から作った、中身を確かめる値の一覧（件数だけ使い回す）
   * @param raw JSON を読み込んだままの1件
   * @param basePath 問題の場所の前に付ける、その件の場所
   */
  public static List<Issue> check(FormDefinition definition, RecordContent content, Object raw, String basePath) {
    List<Issue> schema = shape(raw, basePath);
    if (!schema.isEmpty()) {
      return schema;
    }
    FormData data = FormData.from(JsonObject.of(raw));
    List<Issue> issues = new ArrayList<>();
    issues.addAll(fields(InputSpecs.valuesOf(definition.json()), data.values(), basePath + "/values"));
    issues.addAll(lists(InputSpecs.listsOf(definition.json()), data, basePath));
    issues.addAll(content.check(data, basePath));
    return issues;
  }

  /** 一覧。仕様にない一覧（警告）、一覧ごとの行の数の上限と、行ごとの項目。 */
  private static List<Issue> lists(JsonObject specs, FormData data, String basePath) {
    List<Issue> issues = new ArrayList<>();
    for (String name : data.lists().keySet()) {
      if (!specs.has(name)) {
        issues.add(
            Issue.warning(
                "data.unknown_list", JsonPointer.append(basePath + "/lists", name), "一覧「" + name + "」は帳票の inputs にありません"));
      }
    }
    for (String name : specs.asMap().keySet()) {
      JsonObject spec = specs.object(name);
      List<Map<String, Object>> rows = data.lists().getOrDefault(name, List.of());
      if (spec.has("maxRows") && rows.size() > spec.integer("maxRows", Integer.MAX_VALUE)) {
        int maxRows = spec.integer("maxRows", Integer.MAX_VALUE);
        issues.add(
            Issue.error(
                "data.too_many_rows",
                JsonPointer.append(basePath + "/lists", name),
                "行が多すぎます（" + rows.size() + " 行。上限は " + maxRows + " 行）"));
      }
      JsonObject fields = spec.object("fields");
      for (int index = 0; index < rows.size(); index++) {
        issues.addAll(fields(fields, rows.get(index), JsonPointer.append(JsonPointer.append(basePath + "/lists", name), index)));
      }
    }
    return issues;
  }

  /** 項目。仕様にない項目（警告）、必須の項目の値、値の型と上限・下限。 */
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
        issues.addAll(limits(spec, value, path, name));
      }
    }
    return issues;
  }

  /** inputs の上限・下限（文字数・数値の範囲）。型が合っている値だけを確かめる。 */
  private static List<Issue> limits(JsonObject spec, Object value, String path, String name) {
    if (value instanceof String text && spec.has("maxLength")) {
      int length = text.codePointCount(0, text.length());
      int maxLength = spec.integer("maxLength", Integer.MAX_VALUE);
      if (length > maxLength) {
        return List.of(
            Issue.error("data.too_long", path, "項目「" + name + "」が長すぎます（" + length + " 文字。上限は " + maxLength + " 文字）"));
      }
      return List.of();
    }
    if (value instanceof Number number) {
      double amount = number.doubleValue();
      boolean below = spec.has("min") && amount < spec.number("min");
      boolean above = spec.has("max") && amount > spec.number("max");
      if (below || above) {
        return List.of(
            Issue.error(
                "data.out_of_range",
                path,
                "項目「" + name + "」の値 " + describe(value) + " が範囲（" + bound(spec, "min") + "〜" + bound(spec, "max") + "）の外です"));
      }
    }
    return List.of();
  }

  private static String bound(JsonObject spec, String key) {
    return spec.has(key) ? ScalarValues.toJsString(spec.raw(key)) : "";
  }

  private static boolean matchesType(Object value, String type) {
    return switch (type) {
      case "string" -> value instanceof String;
      case "number" -> value instanceof Number number && Double.isFinite(number.doubleValue());
      // 描くとき（日付の書式）と同じ読み方で、存在する日付か（2月30日などは合わない）を確かめる。
      case "date" -> value instanceof String text && DateFormatter.parseIsoDate(text) != null;
      case "datetime" -> value instanceof String text && DateFormatter.parseIsoDateTime(text) != null;
      case "time" -> value instanceof String text && DateFormatter.parseIsoTime(text) != null;
      default -> true;
    };
  }

  /** 問題の文に書く値（core の JSON.stringify と同じ文字）。 */
  private static String describe(Object value) {
    return value instanceof String text ? JsonText.quote(text) : ScalarValues.toJsString(value);
  }
}
