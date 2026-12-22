package dev.paperloom.pdf.validation.record;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.PaperloomValidator;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 印字データの中身の検証（バーコードにできない値・書体にない文字）。
 * 入力と期待値は test/parity/print-content.json で、core のテストも同じファイルを読む。
 */
class RecordContentTest {

  private static final JsonObject PARITY = ParityCases.read("print-content.json");
  private static final FormDefinition DEFINITION = new FormDefinition(PARITY.object("definition"));

  static Stream<Arguments> cases() {
    return PARITY.objects("cases").stream()
        .map(item -> Arguments.of(Named.of(item.string("name"), item.raw("data")), item.list("issues")));
  }

  @Test
  void 突き合わせ用の帳票定義に問題がない() {
    assertEquals(List.of(), PaperloomValidator.validateDefinition(DEFINITION));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void coreと同じ問題を返す(Object data, List<Object> expected) {
    List<Object> actual =
        PaperloomValidator.validateRecordsJson(DEFINITION, data).stream()
            .map(issue -> (Object) (issue.code() + " " + issue.path()))
            .toList();
    assertEquals(expected, actual);
  }

  @Test
  void 警告として返し印字データの誤りにはしない() {
    List<Issue> issues =
        PaperloomValidator.validateRecordsJson(DEFINITION, PARITY.objects("cases").get(1).raw("data"));
    assertEquals(false, PaperloomValidator.hasErrors(issues));
  }

  private static final JsonObject LIMITS = ParityCases.read("print-limits.json");
  private static final FormDefinition LIMITS_DEFINITION = new FormDefinition(LIMITS.object("definition"));

  static Stream<Arguments> limitCases() {
    return LIMITS.objects("cases").stream()
        .map(item -> Arguments.of(Named.of(item.string("name"), item.raw("data")), item.list("issues")));
  }

  @Test
  void 上限下限の帳票定義に問題がない() {
    assertEquals(List.of(), PaperloomValidator.validateDefinition(LIMITS_DEFINITION));
  }

  /** inputs の上限・下限（maxLength・min・max・maxRows）。入力と期待値は test/parity/print-limits.json。 */
  @ParameterizedTest
  @MethodSource("limitCases")
  void coreと同じ上限下限の問題を返す(Object data, List<Object> expected) {
    List<Object> actual =
        PaperloomValidator.validateRecordsJson(LIMITS_DEFINITION, data).stream()
            .map(issue -> (Object) (issue.code() + " " + issue.path()))
            .toList();
    assertEquals(expected, actual);
  }

  @Test
  void 頁計と繰越と一覧の合計の範囲をcoreと突き合わせる() {
    JsonObject parity = ParityCases.read("sum-limits.json");
    FormDefinition definition = new FormDefinition(parity.object("definition"));
    assertEquals(List.of(), PaperloomValidator.validateDefinition(definition));
    for (JsonObject item : parity.objects("cases")) {
      List<Issue> issues = PaperloomValidator.validateRecordsJson(definition, item.raw("data"));
      assertEquals(item.list("issues"), issues.stream()
          .map(issue -> issue.code() + " " + issue.path() + " " + issue.message()).toList(), item.string("name"));
      assertEquals(!issues.isEmpty(), PaperloomValidator.hasErrors(issues), item.string("name"));
    }
  }
}
