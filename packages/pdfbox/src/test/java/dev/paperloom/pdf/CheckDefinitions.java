package dev.paperloom.pdf;

import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;

/** {@link LibraryCheck} の確認で使う、JSON の文字列から作る帳票定義と指定。 */
final class CheckDefinitions {

  private CheckDefinitions() {}

  /** ページの分け方（pagination の JSON）だけを変えた、文言 honorific（様）を持つ空の帳票定義。 */
  static FormDefinition definition(String pagination) {
    return new FormDefinition(
        object(
            "{\"id\":\"check\",\"version\":1,\"title\":\"確認\",\"texts\":{\"honorific\":\"様\"},"
                + "\"paper\":{\"widthMm\":210,\"heightMm\":297,\"marginMm\":0},\"pagination\":"
                + pagination
                + ",\"body\":{\"type\":\"box\",\"children\":[]}}"));
  }

  static JsonObject object(String json) {
    return JsonObject.of(Json.parse(json));
  }
}
