package dev.paperloom.pdf.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.PaperloomValidator;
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
 * 派生定義の部品の上書きを core と突き合わせる。入力と期待値は test/parity/component-overrides.json で、
 * core のテスト（component-overrides.test.ts）も同じファイルを読む。
 */
class ComponentOverridesParityTest {

  static Stream<Arguments> cases() {
    return ParityCases.read("component-overrides.json").objects("cases").stream()
        .map(item -> Arguments.of(Named.of(item.string("name"), item)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void 上書きした結果がcoreと同じ(JsonObject parityCase) {
    boolean codesOnly = parityCase.bool("codesOnly", false);
    JsonObject files = parityCase.object("files");
    FormDefinition definition;
    List<Issue> issues;
    try {
      definition = DefinitionLoader.resolve(parityCase.object("definition"), files::object);
      issues = PaperloomValidator.validateDefinition(definition);
    } catch (ValidationException error) {
      assertFalse(parityCase.has("body"));
      assertEquals(parityCase.list("issues"), jsonOf(error.issues(), codesOnly));
      return;
    }
    assertEquals(parityCase.list("issues"), jsonOf(issues, codesOnly));
    if (!parityCase.has("body")) {
      return;
    }
    assertEquals(parityCase.list("overrides"), definition.overrides().stream().map(ComponentOverridesParityTest::jsonOf).toList());
    assertEquals(parityCase.raw("body"), definition.json().raw("body"));
  }

  private static List<Object> jsonOf(List<Issue> issues, boolean codesOnly) {
    return issues.stream().map(issue -> jsonOf(issue, codesOnly)).toList();
  }

  /** 形の検証の文言は core と違うので、codesOnly ではコードと場所だけを比べる。 */
  private static Object jsonOf(Issue issue, boolean codesOnly) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("severity", issue.isError() ? "error" : "warning");
    json.put("code", issue.code());
    json.put("path", issue.path());
    if (codesOnly) {
      return json;
    }
    json.put("message", issue.message());
    if (issue.componentId() != null) {
      json.put("componentId", issue.componentId());
    }
    if (issue.source() != null) {
      json.put("source", Map.of("file", issue.source().file(), "path", issue.source().path()));
    }
    return json;
  }

  private static Object jsonOf(ResolvedOverride override) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("componentId", override.componentId());
    json.put("path", override.path());
    json.put("attribute", override.attribute());
    if (override.before() != null) {
      json.put("before", override.before());
    }
    json.put("after", override.after());
    return json;
  }
}
