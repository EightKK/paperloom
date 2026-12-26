package dev.paperloom.pdf.definition;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.values.FieldReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 使う場所の fields が、共通部品の項目と過不足なく対応し、渡す値の種類が合うことを確かめる
 * （core の validation/parts/check-passed-fields.ts と同じ）。
 */
final class PartUseCheck {

  /**
   * 使う場所の問題。
   *
   * @param key 使う場所の中の、問題のある項目（例：fields/postalCode）
   */
  record Problem(String code, String key, String message) {}

  private PartUseCheck() {}

  /**
   * @param fieldSpecs 使う側のファイルの項目の仕様（帳票定義では inputs.values、共通部品では fields）
   * @param texts 使う側のファイルの文言
   */
  static List<Problem> check(
      JsonObject use, JsonObject part, Map<String, Object> fieldSpecs, Map<String, Object> texts) {
    Map<String, Object> passed = use.entries("fields");
    Map<String, Object> expected = part.entries("fields");
    List<Problem> problems = new ArrayList<>();
    for (String name : expected.keySet()) {
      if (!passed.containsKey(name)) {
        problems.add(new Problem("part.missing_field", "fields", "共通部品の項目「" + name + "」に渡す値がありません"));
      }
    }
    passed.forEach(
        (name, reference) -> {
          Problem problem = checkPassed(name, (String) reference, expected, fieldSpecs, texts);
          if (problem != null) {
            problems.add(problem);
          }
        });
    return problems;
  }

  private static Problem checkPassed(
      String name,
      String reference,
      Map<String, Object> expected,
      Map<String, Object> fieldSpecs,
      Map<String, Object> texts) {
    String key = "fields/" + name;
    String expectedType = typeOf(expected, name);
    if (expectedType == null) {
      return new Problem("part.unknown_field", key, "項目「" + name + "」は共通部品の fields にありません");
    }
    FieldReference parsed = FieldReference.parse(reference);
    boolean isText = parsed != null && parsed.kind() == FieldReference.Kind.TEXT;
    if (isText && !texts.containsKey(parsed.name())) {
      return new Problem("reference.unknown_text", key, "文言「" + parsed.name() + "」は texts にありません");
    }
    String actualType = isText ? "string" : typeOf(fieldSpecs, reference);
    if (actualType == null) {
      return new Problem("reference.unknown_field", key, "項目「" + reference + "」は使う側の項目にありません");
    }
    if (!actualType.equals(expectedType)) {
      return new Problem(
          "part.field_type_mismatch",
          key,
          "共通部品の項目「" + name + "」は " + expectedType + " ですが、渡す「" + reference + "」は " + actualType + " です");
    }
    return null;
  }

  private static String typeOf(Map<String, Object> specs, String name) {
    return specs.containsKey(name) ? JsonObject.of(specs.get(name)).string("type") : null;
  }
}
