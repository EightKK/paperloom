package dev.paperloom.pdf.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.PaperloomValidator;
import dev.paperloom.pdf.validation.ValidationException;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** 派生定義の読み込み。core の resolveDefinition と同じ順で確かめ、同じコードで知らせる。 */
class DefinitionLoaderTest {

  private static final String BASE =
      """
      {"formatVersion":1,"id":"base","version":1,"title":"基",
       "paper":{"widthMm":100,"heightMm":50,"marginMm":5},"pagination":{"mode":"single"},
       "inputs":{},"texts":{"honorific":"様"},
       "body":{"type":"box","children":[
         {"type":"text","field":"$text.%s","xMm":0,"yMm":0,"widthMm":50,"heightMm":10}]}}
      """;

  private static final String VARIANT =
      """
      {"formatVersion":1,"extends":"base.json","id":"variant","version":1,"title":"派生",
       "texts":{"%s":"御中"}}
      """;

  @Test
  void 基の定義は重ねる前に単独で検証する() {
    // 基の定義にない文言を派生定義が補っても、基の定義そのものの誤りとして扱う（core と同じ）。
    ValidationException error =
        assertThrows(ValidationException.class, () -> resolve(VARIANT.formatted("greeting"), base("greeting")));
    assertEquals(List.of("reference.extends_base_invalid /extends"), summary(error.issues()));
  }

  @Test
  void 基の定義も派生定義なら問題として知らせる() {
    ValidationException error =
        assertThrows(ValidationException.class, () -> resolve(VARIANT.formatted("honorific"), reference -> object(VARIANT.formatted("x"))));
    assertEquals(List.of("reference.extends_chain /extends"), summary(error.issues()));
  }

  @Test
  void 基の定義を読み込めなければ問題として知らせる() {
    ValidationException error =
        assertThrows(
            ValidationException.class,
            () -> resolve(VARIANT.formatted("honorific"), reference -> { throw new IllegalStateException("ない"); }));
    assertEquals(List.of("reference.extends_not_found /extends"), summary(error.issues()));
  }

  @Test
  void オブジェクトでない基の定義は基の定義の誤りとして知らせる() {
    // core は読み込んだ値をそのまま検証するので、配列の基の定義は「読み込めない」ではなく「誤りがある」になる。
    ValidationException error =
        assertThrows(ValidationException.class, () -> DefinitionLoader.fromJson(VARIANT.formatted("honorific"), reference -> "[]"));
    assertEquals(List.of("reference.extends_base_invalid /extends"), summary(error.issues()));
  }

  @Test
  void extends_が_null_の基の定義も派生定義として知らせる() {
    ValidationException error =
        assertThrows(
            ValidationException.class,
            () -> DefinitionLoader.fromJson(VARIANT.formatted("honorific"), reference -> "{\"extends\":null}"));
    assertEquals(List.of("reference.extends_chain /extends"), summary(error.issues()));
  }

  @Test
  void extends_が_null_の定義は派生定義の形の誤りにする() {
    String variant = VARIANT.formatted("honorific").replace("\"base.json\"", "null");
    ValidationException error =
        assertThrows(ValidationException.class, () -> DefinitionLoader.fromJson(variant, reference -> BASE.formatted("honorific")));
    assertEquals(List.of("schema.invalid /extends"), summary(error.issues()));
  }

  @Test
  void 基の定義にない名前の文言は警告になる() {
    FormDefinition definition = resolve(VARIANT.formatted("typo"), base("honorific"));
    assertEquals(
        List.of("reference.unused_override /texts/typo"),
        summary(PaperloomValidator.validateDefinition(definition)));
  }

  @Test
  void 基の定義に合う派生定義は問題なく重なる() {
    FormDefinition definition = resolve(VARIANT.formatted("honorific"), base("honorific"));
    assertEquals(List.of(), summary(PaperloomValidator.validateDefinition(definition)));
    assertEquals("御中", definition.texts().get("honorific"));
  }

  private static FormDefinition resolve(String variant, Function<String, JsonObject> loadBase) {
    return DefinitionLoader.resolve(object(variant), loadBase);
  }

  private static Function<String, JsonObject> base(String textName) {
    return reference -> object(BASE.formatted(textName));
  }

  private static JsonObject object(String json) {
    return Json.parseObject(json);
  }

  private static List<String> summary(List<Issue> issues) {
    return issues.stream().map(issue -> issue.code() + " " + issue.path()).toList();
  }
}
