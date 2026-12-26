package dev.paperloom.pdf.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 帳票定義の検証の結果（重さ・コード・場所・文と、その順）を core と突き合わせる。入力と期待値は
 * test/parity/definition-rules.json で、core のテスト（definition-rules-parity.test.ts）も同じファイルを読む。
 */
class DefinitionRulesParityTest {

  private static final JsonObject PARITY = ParityCases.read("definition-rules.json");
  /** files にない基の定義を読み込もうとしたときの理由（core のテストと同じ文にして、extends_not_found の文をそろえる）。 */
  private static final String NOT_FOUND = "ファイルがありません";

  static Stream<Arguments> cases() {
    return PARITY.objects("cases").stream().map(item -> Arguments.of(Named.of(item.string("name"), item)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void coreと同じ問題を同じ順に返す(JsonObject parityCase) {
    List<JsonObject> expected = parityCase.objects("issues");
    List<Issue> actual = issuesOf(parityCase);
    List<String> actualSummaries = new ArrayList<>();
    for (int index = 0; index < actual.size(); index++) {
      Issue issue = actual.get(index);
      boolean withMessage = index >= expected.size() || messageOf(expected.get(index)) != null;
      String place = placeOf(issue.path(), issue.componentId());
      actualSummaries.add(summary(severityOf(issue), issue.code(), place, withMessage ? issue.message() : null));
    }
    List<String> expectedSummaries =
        expected.stream()
            .map(
                issue -> {
                  String place = placeOf(issue.string("path"), issue.string("componentId", null));
                  return summary(issue.string("severity"), issue.string("code"), place, messageOf(issue));
                })
            .toList();
    assertEquals(expectedSummaries, actualSummaries);
  }

  @Test
  void 文を比べないのは形の誤りだけ() {
    for (JsonObject parityCase : PARITY.objects("cases")) {
      for (JsonObject issue : parityCase.objects("issues")) {
        if (!issue.has("message")) {
          assertEquals("schema.invalid", issue.string("code"), parityCase.string("name"));
        }
        assertTrue(!issue.has("javaMessage") || issue.has("message"), parityCase.string("name"));
      }
    }
  }

  /** files があれば派生定義として基の定義と重ねてから、なければそのまま検証する（core のテストと同じ）。 */
  private static List<Issue> issuesOf(JsonObject parityCase) {
    Object input = definitionOf(parityCase);
    if (!parityCase.has("files")) {
      return PaperloomValidator.validateDefinitionJson(input);
    }
    JsonObject files = parityCase.object("files");
    try {
      FormDefinition definition =
          DefinitionLoader.resolve(
              JsonObject.of(input),
              reference -> {
                if (!files.has(reference)) {
                  throw new IllegalStateException(NOT_FOUND);
                }
                return JsonObject.of(definitionOf(files.object(reference)));
              });
      return PaperloomValidator.validateDefinition(definition);
    } catch (ValidationException error) {
      return error.issues();
    }
  }

  /** definition か、bases の base に with の項目を重ねたもの（最上位の項目ごとに置き換える）。 */
  private static Object definitionOf(JsonObject spec) {
    if (spec.has("definition")) {
      return spec.raw("definition");
    }
    Map<String, Object> definition = new LinkedHashMap<>(PARITY.object("bases").object(spec.string("base")).asMap());
    definition.putAll(spec.entries("with"));
    return definition;
  }

  /** core と同じ書き方の重さ（error・warning）。 */
  private static String severityOf(Issue issue) {
    return issue.isError() ? "error" : "warning";
  }

  /** 比べる文。Java の文だけが違うときは javaMessage。書いていなければ null（文を比べない）。 */
  private static String messageOf(JsonObject issue) {
    return issue.has("javaMessage") ? issue.string("javaMessage") : issue.string("message", null);
  }

  /** 場所と部品の id。id は、期待値に書いていなければ結果にも付かないことを確かめる。 */
  private static String placeOf(String path, String componentId) {
    return componentId == null ? path : path + "（" + componentId + "）";
  }

  private static String summary(String severity, String code, String path, String message) {
    return severity + " " + code + " " + path + (message == null ? "" : " " + message);
  }
}
