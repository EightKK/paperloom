package dev.paperloom.pdf.validation;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.values.ScalarValues;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 印字データの仕様（inputs）のうち、スキーマ（項目ごとの形）では表せない決まりを確かめる（core の inputs-rule.ts と同じ）。
 * 数値の項目の min は max 以下にする。どの値も範囲に入らない仕様は、値のあるすべての印字データを
 * data.out_of_range にしてしまうので、形の誤りとして schema.invalid で知らせる。
 */
final class InputsRule {

  private InputsRule() {}

  static List<Issue> check(JsonObject definition) {
    JsonObject inputs = definition.object("inputs");
    List<Issue> issues = new ArrayList<>();
    issues.addAll(fieldSpecs(inputs.optionalObject("values").orElse(JsonObject.empty()), "/inputs/values"));
    JsonObject lists = inputs.optionalObject("lists").orElse(JsonObject.empty());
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
      if (!"number".equals(spec.string("type")) || !spec.has("min") || !spec.has("max")) {
        continue;
      }
      if (spec.number("min") <= spec.number("max")) {
        continue;
      }
      issues.add(
          Issue.error(
              "schema.invalid",
              JsonPointer.append(JsonPointer.append(basePath, entry.getKey()), "min"),
              "min（" + ScalarValues.toJsString(spec.raw("min")) + "）が max（" + ScalarValues.toJsString(spec.raw("max"))
                  + "）より大きくなっています。min は max 以下にしてください"));
    }
    return issues;
  }
}
