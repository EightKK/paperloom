package dev.paperloom.pdf.values;

import dev.paperloom.pdf.json.JsonObject;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一覧の行の累計（先頭から何行目の手前までの、明細の行の合計）を、一覧・項目ごとに1回だけ数えて覚えておく。
 * core の values/running-totals.ts と同じもの。
 *
 * <p>繰越（$page.carriedSum）はページごとに前のページまでのすべての行を、合計（$list.一覧.sum）はすべての行を足す。
 * 10進の値として正確に足す（BigDecimal）のは double の足し算より遅く、参照のたびに足し直すと、1万行を 10 行ずつの
 * ページにして毎ページ繰越を描くだけで 0.5〜1 秒かかる。そこで {@link dev.paperloom.pdf.pagination.Paginator} が
 * 1回の呼び出しに1つ作り、すべてのページの scope で共有する（印字データは Paginator の後で書き換えない）。
 * 10進の足し算は順序によらず同じ値になるので、行を1つずつ足した結果と変わらない。
 */
public final class RunningTotals {

  /** 一覧（同じ List のオブジェクト）ごとの、項目の名前と累計の表。 */
  private final Map<List<Map<String, Object>>, Map<String, PrefixSums>> tables = new IdentityHashMap<>();

  /**
   * rows の先頭から end 行の手前までのうち、condition を満たす行（null ならすべての行）の field の合計。
   * 数値でない値は数えない。ページを別々のスレッドで描いても表を壊さないよう、同期する。
   */
  public synchronized double sumBefore(
      List<Map<String, Object>> rows, JsonObject condition, String field, int end) {
    Map<String, PrefixSums> byField = tables.computeIfAbsent(rows, key -> new HashMap<>());
    PrefixSums table = byField.get(field);
    if (table == null || table.condition() != condition) {
      table = new PrefixSums(condition, prefixSumsOf(rows, condition, field));
      byField.put(field, table);
    }
    int index = Math.min(Math.max(end, 0), rows.size());
    return ScalarValues.toNearestDouble(table.sums()[index]);
  }

  /** sums[i] は先頭から i 行の手前までの合計（sums[0] は 0）。 */
  private record PrefixSums(JsonObject condition, BigDecimal[] sums) {}

  private static BigDecimal[] prefixSumsOf(
      List<Map<String, Object>> rows, JsonObject condition, String field) {
    BigDecimal[] sums = new BigDecimal[rows.size() + 1];
    BigDecimal total = BigDecimal.ZERO;
    sums[0] = total;
    int index = 0;
    for (Map<String, Object> row : rows) {
      Object value = row.get(field);
      if (ScalarValues.isFiniteNumber(value) && (condition == null || Conditions.evaluateRow(condition, row))) {
        total = total.add(ScalarValues.toDecimal((Number) value));
      }
      sums[++index] = total;
    }
    return sums;
  }
}
