package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import java.util.List;

/**
 * どちらか1つだけを書く項目（text と field、src と field など）が、ちょうど1つ書かれているかを確かめる
 * （core の validation/rules/exactly-one-of.ts と同じ）。スキーマでは項目ごとに省略できるとしか表せないので、
 * 意味の検証で確かめる。
 */
final class ExactlyOneOf {

  private ExactlyOneOf() {}

  /**
   * @param keys 1つだけを書く項目の名前
   * @param message 0個か2個以上のときに知らせる文
   * @return ちょうど1つなら空、そうでなければ schema.exactly_one_of を1件
   */
  static List<Issue> check(JsonObject object, List<String> keys, String path, String message) {
    long count = keys.stream().filter(object::has).count();
    return count == 1 ? List.of() : List.of(Issue.error("schema.exactly_one_of", path, message));
  }
}
