package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;

/**
 * 帳票定義の inputs（印字データの仕様）の values と lists。どちらも省略できるので、ないときは空のオブジェクトにする
 * （core の definition.inputs.values ?? {} と同じ）。inputs そのものはスキーマで必須なので、形を確かめた後に使う。
 */
public final class InputSpecs {

  private InputSpecs() {}

  /** 1枚に1つずつある項目の仕様（inputs.values）。 */
  public static JsonObject valuesOf(JsonObject definition) {
    return definition.object("inputs").optionalObject("values").orElse(JsonObject.empty());
  }

  /** 一覧の仕様（inputs.lists）。 */
  public static JsonObject listsOf(JsonObject definition) {
    return definition.object("inputs").optionalObject("lists").orElse(JsonObject.empty());
  }
}
