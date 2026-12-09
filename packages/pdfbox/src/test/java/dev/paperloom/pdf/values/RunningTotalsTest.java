package dev.paperloom.pdf.values;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.json.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** 一覧の行の累計（core の running-totals.test.ts と同じ観点）。 */
class RunningTotalsTest {

  private static final JsonObject DETAIL = JsonObject.of(Map.of("field", "kind", "equals", "detail"));

  private static final List<Map<String, Object>> ROWS =
      List.of(
          row("detail", 0.1),
          row("detail", 0.7),
          row("subtotal", 0.8),
          row("detail", 0.105),
          row("detail", "x"),
          row("detail", null),
          Map.of("kind", "detail"));

  private static Map<String, Object> row(String kind, Object amount) {
    Map<String, Object> row = new HashMap<>();
    row.put("kind", kind);
    row.put("amount", amount);
    return row;
  }

  @Test
  void 先頭から_end_行の手前までの条件を満たす数値の行を足す() {
    RunningTotals totals = new RunningTotals();
    List<Double> sums =
        IntStream.of(0, 1, 2, 3, 4, 7).mapToObj(end -> totals.sumBefore(ROWS, DETAIL, "amount", end)).toList();
    assertEquals(List.of(0.0, 0.1, 0.8, 0.8, 0.905, 0.905), sums);
    assertEquals(1.705, totals.sumBefore(ROWS, null, "amount", ROWS.size()));
  }

  @Test
  void どの_end_でもその手前までの行を_sumOf_で足した値と同じになる() {
    RunningTotals totals = new RunningTotals();
    List<Map<String, Object>> amounts = new ArrayList<>();
    for (int index = 0; index < 50; index++) {
      amounts.add(Map.of("amount", index * 37 / 1000.0));
    }
    for (int end = 0; end <= amounts.size(); end++) {
      assertEquals(
          ValueResolver.sumOf(amounts.subList(0, end), "amount"), totals.sumBefore(amounts, null, "amount", end));
    }
  }

  @Test
  void end_が範囲の外なら0行か全部の行にする() {
    RunningTotals totals = new RunningTotals();
    assertEquals(0.0, totals.sumBefore(ROWS, DETAIL, "amount", -1));
    assertEquals(0.905, totals.sumBefore(ROWS, DETAIL, "amount", Integer.MAX_VALUE));
  }

  @Test
  void 同じ一覧でも項目と条件が変われば数え直す() {
    RunningTotals totals = new RunningTotals();
    List<Map<String, Object>> lines =
        List.of(
            Map.of("kind", "detail", "amount", 1, "quantity", 10),
            Map.of("kind", "subtotal", "amount", 1, "quantity", 10));
    assertEquals(1.0, totals.sumBefore(lines, DETAIL, "amount", 2));
    assertEquals(10.0, totals.sumBefore(lines, DETAIL, "quantity", 2));
    assertEquals(2.0, totals.sumBefore(lines, null, "amount", 2));
    assertEquals(1.0, totals.sumBefore(lines, DETAIL, "amount", 2));
  }
}
