package dev.paperloom.pdf.pagination;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.PaperloomValidator;
import dev.paperloom.pdf.values.ScalarValues;
import dev.paperloom.pdf.values.ValueResolver;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * fixedRows のページ分けと集計の参照（$page.isLast、detailWhen で絞った合計と件数）。
 * 入力と期待値は test/parity/aggregates.json で、core のテストも同じファイルを読む。
 */
class AggregatesParityTest {

  @Test
  void coreと同じページと値になる() {
    JsonObject parity = ParityCases.read("aggregates.json");
    FormDefinition definition = new FormDefinition(parity.object("definition"));
    assertEquals(List.of(), PaperloomValidator.validateDefinition(definition));
    List<FormData> records = List.of(FormData.from(parity.object("data")));
    List<String> references = parity.list("references").stream().map(String::valueOf).toList();
    List<List<String>> actual =
        Paginator.paginate(definition, records, 0).stream()
            .map(
                page ->
                    references.stream()
                        .map(reference -> ScalarValues.toJsString(ValueResolver.resolve(reference, page.scope())))
                        .toList())
            .toList();
    List<List<String>> expected =
        parity.list("pages").stream()
            .map(page -> ((List<?>) page).stream().map(ScalarValues::toJsString).toList())
            .toList();
    assertEquals(expected, actual);
  }
}
