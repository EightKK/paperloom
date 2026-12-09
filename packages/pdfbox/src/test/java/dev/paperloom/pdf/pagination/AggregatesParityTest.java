package dev.paperloom.pdf.pagination;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.PaperloomValidator;
import dev.paperloom.pdf.values.ScalarValues;
import dev.paperloom.pdf.values.ValueFormatter;
import dev.paperloom.pdf.values.ValueResolver;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * fixedRows のページ分けと集計の参照（$page.isLast、detailWhen で絞った合計と件数、小数の合計の丸めの境目）。
 * 入力と期待値は test/parity/aggregates.json で、core のテストも同じファイルを読む。
 */
class AggregatesParityTest {

  private static final JsonObject PARITY = ParityCases.read("aggregates.json");

  private static final FormDefinition DEFINITION = new FormDefinition(PARITY.object("definition"));

  static Stream<Arguments> cases() {
    return PARITY.objects("cases").stream().map(item -> Arguments.of(Named.of(item.string("name"), item)));
  }

  @Test
  void 突き合わせ用の帳票定義に問題がない() {
    assertEquals(List.of(), PaperloomValidator.validateDefinition(DEFINITION));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void coreと同じページと値になる(JsonObject item) {
    List<FormData> records = List.of(FormData.from(item.object("data")));
    List<String> references = item.list("references").stream().map(String::valueOf).toList();
    List<List<Object>> values =
        Paginator.paginate(DEFINITION, records, 0).stream()
            .map(page -> references.stream().map(reference -> ValueResolver.resolve(reference, page.scope())).toList())
            .toList();
    assertEquals(textsOf(item.list("pages"), ScalarValues::toJsString), textsOf(values, ScalarValues::toJsString));
    JsonObject options = item.object("textOptions");
    List<List<String>> formatted = textsOf(values, value -> ValueFormatter.format(value, options, Map.of()));
    assertEquals(textsOf(item.list("formatted"), String::valueOf), formatted);
  }

  /** ページごとの値の並びを文字にする（JSON の数は Integer・Long・Double で読むので、文字にして比べる）。 */
  private static List<List<String>> textsOf(List<?> pages, Function<Object, String> text) {
    return pages.stream().map(page -> ((List<?>) page).stream().map(text).toList()).toList();
  }
}
