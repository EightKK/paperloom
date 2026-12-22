package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.JsonPointer;
import dev.paperloom.pdf.values.ScalarValues;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 印字データの仕様（inputs）のうち、スキーマ（項目ごとの形）では表せない決まりを確かめる（core の validation/rules/inputs-rule.ts と同じ規則）。
 * 数値の項目の min は max 以下にする。どの値も範囲に入らない仕様は、値のあるすべての印字データを
 * data.out_of_range にしてしまうので、形の誤りとして schema.invalid で知らせる。
 * 範囲が印字データの数の範囲（±SAFE_NUMBER_LIMIT）と重ならない仕様も、入れられる値がないので同じく知らせる。
 */
public final class InputsRule {

  /** 印字データの数の範囲（JavaScript の Number.MAX_SAFE_INTEGER。core の SAFE_NUMBER_LIMIT と同じ）。 */
  public static final double SAFE_NUMBER_LIMIT = 9007199254740991.0;

  private InputsRule() {}

  public static List<Issue> check(JsonObject definition) {
    List<Issue> issues = new ArrayList<>();
    issues.addAll(fieldSpecs(InputSpecs.valuesOf(definition), "/inputs/values"));
    JsonObject lists = InputSpecs.listsOf(definition);
    for (String name : lists.asMap().keySet()) {
      String path = JsonPointer.append(JsonPointer.append("/inputs/lists", name), "fields");
      issues.addAll(fieldSpecs(lists.object(name).object("fields"), path));
    }
    return issues;
  }

  private static List<Issue> fieldSpecs(JsonObject specs, String basePath) {
    List<Issue> issues = new ArrayList<>();
    for (Map.Entry<String, Object> entry : specs.asMap().entrySet()) {
      JsonObject spec = JsonObject.of(entry.getValue());
      if (!"number".equals(spec.string("type"))) {
        continue;
      }
      checkRange(spec, JsonPointer.append(basePath, entry.getKey()), issues);
    }
    return issues;
  }

  private static void checkRange(JsonObject spec, String path, List<Issue> issues) {
    if (spec.has("min") && spec.has("max") && spec.number("min") > spec.number("max")) {
      issues.add(
          Issue.error(
              "schema.invalid",
              JsonPointer.append(path, "min"),
              "min（" + ScalarValues.toJsString(spec.raw("min")) + "）が max（" + ScalarValues.toJsString(spec.raw("max"))
                  + "）より大きくなっています。min は max 以下にしてください"));
    } else if (spec.has("min") && spec.number("min") > SAFE_NUMBER_LIMIT) {
      issues.add(
          Issue.error(
              "schema.invalid",
              JsonPointer.append(path, "min"),
              "min（" + ScalarValues.toJsString(spec.raw("min")) + "）が印字データの数の上限（9007199254740991）を超えており、"
                  + "入れられる値がありません。min を上限以下にしてください"));
    } else if (spec.has("max") && spec.number("max") < -SAFE_NUMBER_LIMIT) {
      issues.add(
          Issue.error(
              "schema.invalid",
              JsonPointer.append(path, "max"),
              "max（" + ScalarValues.toJsString(spec.raw("max")) + "）が印字データの数の下限（-9007199254740991）より小さく、"
                  + "入れられる値がありません。max を下限以上にしてください"));
    }
  }
}
