package dev.paperloom.pdf.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.PaperloomValidator;
import dev.paperloom.pdf.validation.PartValidator;
import dev.paperloom.pdf.validation.ValidationException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 共通部品の展開と検証を core と突き合わせる。入力と期待値は test/parity/form-parts.json で、
 * core のテスト（form-parts.test.ts）も同じファイルを読む。
 */
class FormPartsParityTest {

  private static final JsonObject PARITY = ParityCases.read("form-parts.json");

  static Stream<Arguments> cases() {
    return named("cases");
  }

  static Stream<Arguments> partCases() {
    return named("partCases");
  }

  private static Stream<Arguments> named(String key) {
    return PARITY.objects(key).stream().map(item -> Arguments.of(Named.of(item.string("name"), item)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void 帳票に組み込んだ結果がcoreと同じ(JsonObject parityCase) {
    JsonObject files = parityCase.object("files");
    FormDefinition definition;
    try {
      definition =
          DefinitionLoader.resolve(
              parityCase.object("definition"),
              reference -> {
                if (!files.has(reference)) {
                  throw new IllegalStateException("ファイルがありません");
                }
                return files.object(reference);
              });
    } catch (ValidationException error) {
      assertEquals(expectedIssues(parityCase), jsonOf(error.issues()));
      return;
    }
    assertEquals(expectedIssues(parityCase), jsonOf(PaperloomValidator.validateDefinition(definition)));
    if (!parityCase.has("parts")) {
      return;
    }
    assertEquals(parityCase.list("parts").toString(), definition.parts().stream().map(FormPartsParityTest::jsonOf).toList().toString());
    parityCase.object("expanded").asMap().forEach((key, value) -> assertEquals(value, definition.json().raw(key), key));
  }

  @ParameterizedTest
  @MethodSource("partCases")
  void 共通部品のファイルの検証がcoreと同じ(JsonObject parityCase) {
    assertEquals(expectedIssues(parityCase), jsonOf(PartValidator.validate(parityCase.raw("part"))));
  }

  private static List<Object> expectedIssues(JsonObject parityCase) {
    return parityCase.list("issues");
  }

  private static List<Object> jsonOf(List<Issue> issues) {
    return issues.stream().map(FormPartsParityTest::jsonOf).toList();
  }

  private static Object jsonOf(Issue issue) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("severity", issue.isError() ? "error" : "warning");
    json.put("code", issue.code());
    json.put("path", issue.path());
    json.put("message", issue.message());
    if (issue.componentId() != null) {
      json.put("componentId", issue.componentId());
    }
    if (issue.source() != null) {
      json.put("source", Map.of("file", issue.source().file(), "path", issue.source().path()));
    }
    return json;
  }

  private static Object jsonOf(ResolvedPart part) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("id", part.id());
    json.put("partId", part.partId());
    json.put("version", part.version());
    json.put("title", part.title());
    json.put("file", part.file());
    json.put("path", part.path());
    if (part.parentId() != null) {
      json.put("parentId", part.parentId());
    }
    return json;
  }
}
