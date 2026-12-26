package dev.paperloom.pdf.values;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.values.TableRowPlan.PlannedRow;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 表の行のグループと改ページの決まり。入力と期待値は test/parity/table-row-plan.json で、core のテストも同じファイルを読む。 */
class TableRowPlanTest {

  private record Expected(boolean hasHeader, List<Object> rows) {}

  static Stream<Arguments> cases() {
    return ParityCases.read("table-row-plan.json").objects("cases").stream()
        .map(item -> Arguments.of(Named.of(item.string("name"), item)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void coreと同じ集まりに分ける(JsonObject item) {
    List<Map<String, Object>> rows = item.objects("rows").stream().map(JsonObject::asMap).toList();
    List<Expected> groups =
        TableRowPlan.of(item.object("table"), rows).stream()
            .map(group -> new Expected(group.hasHeader(), group.rows().stream().<Object>map(TableRowPlanTest::describe).toList()))
            .toList();
    List<Expected> expected =
        item.objects("expected").stream()
            .map(group -> new Expected(group.bool("hasHeader", false), List.copyOf(group.list("rows"))))
            .toList();
    assertEquals(expected, groups);
  }

  private static String describe(PlannedRow row) {
    String rules = row.keepRules().stream().map(TableRowPlan.KeepRule::json).collect(Collectors.joining(","));
    return (row.index() + " " + row.breakBefore().name().toLowerCase(Locale.ROOT) + " " + rules).strip();
  }
}
