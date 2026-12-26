package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.values.DateFormatter;
import dev.paperloom.pdf.values.FieldReference;
import dev.paperloom.pdf.values.ValueFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 部品の書式（format）を確かめる（core の validation/rules/format-rule.ts と同じ規則・同じ順）。
 *
 * <ul>
 *   <li>名前で参照した書式が、帳票定義の formats にあるか
 *   <li>書式の種類が、値の型に合っているか（日付の書式を数値に使っていないか、など）
 * </ul>
 */
public final class FormatRule {

  private FormatRule() {}

  public static List<Issue> check(JsonObject definition, List<ComponentVisit> visits) {
    // 名前の書式は、描くとき（ValueFormatter）と同じ探し方で探す。
    Map<String, JsonObject> formats = new FormDefinition(definition).formats();
    List<Issue> issues = new ArrayList<>();
    for (ComponentVisit visit : visits) {
      issues.addAll(formats(definition, formats, visit));
    }
    return issues;
  }

  private static List<Issue> formats(JsonObject definition, Map<String, JsonObject> formats, ComponentVisit visit) {
    JsonObject component = visit.component();
    String path = visit.path();
    switch (visit.type()) {
      case "text" -> {
        if (component.has("field") && component.has("format")) {
          return format(component.raw("format"), referenceType(definition, component.string("field")), path + "/format", formats);
        }
        return List.of();
      }
      case "table", "fixedTable" -> {
        JsonObject lists = InputSpecs.listsOf(definition);
        String source = component.string("source");
        JsonObject fields = lists.has(source) ? lists.object(source).object("fields") : JsonObject.empty();
        List<Issue> issues = new ArrayList<>();
        for (ColumnCell part : ColumnCell.textPartsOf(component, path)) {
          JsonObject cell = part.cell();
          if (cell.has("format")) {
            String type = fields.has(cell.string("field")) ? fields.object(cell.string("field")).string("type") : null;
            issues.addAll(format(cell.raw("format"), type, part.path() + "/format", formats));
          }
        }
        return issues;
      }
      default -> {
        // 書式を持たない部品。
        return List.of();
      }
    }
  }

  /**
   * 参照が指す値の型。$page.sum などの集計と番号・数は数値、$text と部の表示名・名前（$copy.label・$copy.id）は文字。
   * 分からなければ null。
   */
  private static String referenceType(JsonObject definition, String field) {
    FieldReference reference = FieldReference.parse(field);
    if (reference == null) {
      return null;
    }
    JsonObject values = InputSpecs.valuesOf(definition);
    return switch (reference.kind()) {
      case VALUE -> values.has(reference.name()) ? values.object(reference.name()).string("type") : null;
      case TEXT -> "string";
      case COPY -> "label".equals(reference.name()) || "id".equals(reference.name()) ? "string" : "number";
      // 真偽値。数値・日付の書式は当たらず、型の決まった項目でもないので比べない。
      case PAGE_IS_LAST -> null;
      default -> "number";
    };
  }

  /**
   * @param spec 部品の format（書式の名前か、その場で書いた書式）
   * @param valueType 書式をかける値の型。分からないときは null（比べない）
   */
  private static List<Issue> format(Object spec, String valueType, String path, Map<String, JsonObject> formats) {
    JsonObject format = ValueFormatter.resolveFormat(spec, formats);
    if (format == null) {
      return List.of(Issue.error("reference.unknown_format", path, "書式「" + spec + "」が帳票定義の formats にありません"));
    }
    String type = String.valueOf(format.raw("type"));
    // 日付の書式は date・datetime・time のどれにも使える。時刻を書く書式を date に、日付を書く書式を time に使うと、
    // その部分は書式の文字のまま出る。
    if ("date".equals(type) && "date".equals(valueType) && DateFormatter.hasTimeTokens(format.string("pattern"))) {
      return List.of(
          Issue.warning(
              "reference.format_type_mismatch",
              path,
              "時刻（HH・H・hh・mm・ss）を書く日付の書式を date の値に使っています。時刻は書式の文字のまま表示されます。"
                  + "時刻も印字するなら、項目の型を datetime にしてください"));
    }
    if ("date".equals(type) && "time".equals(valueType) && DateFormatter.hasDateTokens(format.string("pattern"))) {
      return List.of(
          Issue.warning(
              "reference.format_type_mismatch",
              path,
              "日付（yyyy・yy・M・d・EEE）を書く書式を time の値に使っています。日付は書式の文字のまま表示されます。"
                  + "日付も印字するなら、項目の型を datetime にしてください"));
    }
    List<String> expected =
        "date".equals(type)
            ? List.of("date", "datetime", "time")
            : "number".equals(type) ? List.of("number") : null;
    if (expected == null || valueType == null || expected.contains(valueType)) {
      return List.of();
    }
    return List.of(
        Issue.warning(
            "reference.format_type_mismatch", path, type + " の書式を " + valueType + " の値に使っています。値がそのまま表示されることがあります"));
  }
}
