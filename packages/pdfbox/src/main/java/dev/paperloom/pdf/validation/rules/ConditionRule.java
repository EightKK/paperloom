package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 部品と透かしの表示の条件（when）、表の行の書式（rowStyles）と改ページの指定（rowBreaks）、一覧の明細の行の条件（detailWhen）の形と参照を確かめる
 * （core の validation/rules/condition-rule.ts と同じ規則・同じ順）。
 *
 * <ul>
 *   <li>比べる条件は field と比べ方をちょうど1つ、組み合わせは all・any・not のどれか1つ
 *   <li>when の field の参照が inputs にあり、その帳票で使えること
 *   <li>行の書式・改ページの指定・明細の行の条件の field が、その一覧の行の項目であること
 * </ul>
 */
public final class ConditionRule {

  private static final List<String> OPERATORS =
      List.of("equals", "notEquals", "in", "notIn", "isEmpty", "greaterThan", "greaterOrEqual", "lessThan", "lessOrEqual");
  private static final List<String> GROUPS = List.of("all", "any", "not");

  /** 条件の field の参照を確かめる関数。部品の when と、一覧の行の条件とで読み方が違う。 */
  @FunctionalInterface
  private interface FieldCheck {
    List<Issue> check(String field, String path);
  }

  private ConditionRule() {}

  public static List<Issue> check(JsonObject definition, List<ComponentVisit> visits) {
    FieldCheck scopeField = (field, path) -> ReferenceChecks.scopeReference(definition, field, path);
    List<Issue> issues = new ArrayList<>();
    for (ComponentVisit visit : visits) {
      if (visit.component().has("when")) {
        issues.addAll(condition(visit.component().object("when"), visit.path() + "/when", scopeField));
      }
    }
    if (definition.has("watermark") && definition.object("watermark").has("when")) {
      issues.addAll(condition(definition.object("watermark").object("when"), "/watermark/when", scopeField));
    }
    for (ComponentVisit visit : visits) {
      issues.addAll(rowConditions(definition, visit, "rowStyles"));
      issues.addAll(rowConditions(definition, visit, "rowBreaks"));
    }
    issues.addAll(detailConditions(definition));
    return issues;
  }

  /** 表の行の書式（rowStyles）か改ページの指定（rowBreaks）の条件。field は表の一覧の行の項目名。 */
  private static List<Issue> rowConditions(JsonObject definition, ComponentVisit visit, String name) {
    JsonObject table = visit.component();
    if (!table.has(name)) {
      return List.of();
    }
    String source = table.string("source");
    FieldCheck rowField = (field, path) -> ReferenceChecks.rowField(definition, source, field, path);
    List<Issue> issues = new ArrayList<>();
    List<JsonObject> items = table.objects(name);
    for (int index = 0; index < items.size(); index++) {
      issues.addAll(condition(items.get(index).object("when"), visit.path() + "/" + name + "/" + index + "/when", rowField));
    }
    return issues;
  }

  /** 一覧の明細の行の条件（inputs.lists の detailWhen）。field はその一覧の行の項目名。 */
  private static List<Issue> detailConditions(JsonObject definition) {
    JsonObject lists = InputSpecs.listsOf(definition);
    List<Issue> issues = new ArrayList<>();
    for (String name : lists.asMap().keySet()) {
      JsonObject list = lists.object(name);
      if (list.has("detailWhen")) {
        FieldCheck rowField = (field, path) -> ReferenceChecks.rowField(definition, name, field, path);
        issues.addAll(condition(list.object("detailWhen"), "/inputs/lists/" + name + "/detailWhen", rowField));
      }
    }
    return issues;
  }

  /** 条件の形と参照を確かめる。組み合わせ（all・any・not）は中の条件をたどる。 */
  private static List<Issue> condition(JsonObject condition, String path, FieldCheck checkField) {
    // 書いてある項目を数える。equals・notEquals は null も書ける（空と等しい）ので、値が null の項目も数える
    // （core の condition-rule.ts の !== undefined と同じ。has は null を「ない」とみなす）。
    Map<String, Object> written = condition.asMap();
    List<String> groups = GROUPS.stream().filter(written::containsKey).toList();
    long operators = OPERATORS.stream().filter(written::containsKey).count();
    if (groups.isEmpty()) {
      if (!written.containsKey("field") || operators != 1) {
        return List.of(
            Issue.error(
                "schema.exactly_one_of",
                path,
                "when には field と、比べ方（" + String.join("・", OPERATORS) + "）のどれか1つを書いてください"));
      }
      return checkField.check(condition.string("field"), path + "/field");
    }
    if (groups.size() > 1 || operators > 0 || written.containsKey("field")) {
      return List.of(Issue.error("schema.exactly_one_of", path, "all・any・not は1つだけを書き、field や比べ方と一緒には書けません"));
    }
    if (condition.has("not")) {
      return condition(condition.object("not"), path + "/not", checkField);
    }
    String group = groups.get(0);
    List<Issue> issues = new ArrayList<>();
    List<JsonObject> children = condition.objects(group);
    for (int index = 0; index < children.size(); index++) {
      issues.addAll(condition(children.get(index), path + "/" + group + "/" + index, checkField));
    }
    return issues;
  }
}
