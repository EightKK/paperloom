package dev.paperloom.pdf.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.JsonObject;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 印字データの検証。読み込んだままの JSON を、FormData にする前に確かめる。
 * 入力と期待値は test/parity/print-data.json で、core のテストも同じファイルを読む。
 */
class RecordValidationTest {

  private static final JsonObject PARITY = ParityCases.read("print-data.json");
  private static final FormDefinition DEFINITION = new FormDefinition(PARITY.object("definition"));

  static Stream<Arguments> cases() {
    return PARITY.objects("cases").stream()
        .map(item -> Arguments.of(Named.of(item.string("name"), item.raw("data")), item.list("issues")));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void coreと同じ問題を返す(Object data, List<Object> expected) {
    assertEquals(expected, summary(PaperloomValidator.validateRecordsJson(DEFINITION, data)));
  }

  @Test
  void 形の合わない印字データは黙って捨てずに例外にする() {
    ValidationException error =
        assertThrows(ValidationException.class, () -> FormData.listFromJson("[{\"values\":{},\"lists\":{\"lines\":5}}]"));
    assertEquals(List.of("data.invalid /0/lists/lines"), summary(error.issues()));
  }

  private static List<Object> summary(List<Issue> issues) {
    return issues.stream().map(issue -> (Object) (issue.code() + " " + issue.path())).toList();
  }
}
