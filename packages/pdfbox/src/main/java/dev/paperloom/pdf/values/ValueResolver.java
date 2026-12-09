package dev.paperloom.pdf.values;

import dev.paperloom.pdf.json.JsonObject;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 部品の field に書いた参照から値を取り出す。core の values/resolve-value.ts と同じ規則。
 * 参照の書き方は {@link FieldReference}。
 */
public final class ValueResolver {

  private ValueResolver() {}

  /** 参照の値。値がない・文法に合わない参照のときは null（参照の誤りは帳票定義の検証で見つける）。 */
  public static Object resolve(String reference, RenderScope scope) {
    FieldReference parsed = FieldReference.parse(reference);
    if (parsed == null) {
      return null;
    }
    return switch (parsed.kind()) {
      case VALUE -> scope.values().get(parsed.name());
      case PAGE_NUMBER, PAGE_COUNT, PAGE_IS_LAST, PAGE_SUM, PAGE_CARRIED_SUM -> pageValue(parsed, scope);
      case LIST_COUNT, LIST_SUM -> listValue(parsed, scope);
      case RECORD_NUMBER -> scope.record().number();
      case RECORD_COUNT -> scope.record().count();
      case TEXT -> scope.texts().get(parsed.name());
      case COPY -> copyValue(parsed.name(), scope);
    };
  }

  private static Object copyValue(String name, RenderScope scope) {
    RenderScope.CopyScope copy = scope.copy();
    if (copy == null) {
      return null;
    }
    return switch (name) {
      case "label" -> copy.label();
      case "id" -> copy.id();
      case "number" -> copy.number();
      case "count" -> copy.count();
      default -> null;
    };
  }

  /** 表の行から項目の値を取り出す。 */
  public static Object rowValue(Map<String, Object> row, String field) {
    return row.get(field);
  }

  /** 固定の文言。「$text.名前」なら texts の文言（なければ空）にする（core の values/resolve-label.ts と同じ）。 */
  public static String resolveLabel(String label, Map<String, String> texts) {
    String name = FieldReference.textNameOf(label);
    return name == null ? label : texts.getOrDefault(name, "");
  }

  /**
   * 数値の項目を合計する。数値でない値は数えない。各行の値を10進の値（{@link ScalarValues#toDecimal}）として
   * 正確に足し、和を1回だけ最も近い double に丸める（core の values/resolve-value.ts の sumOf と同じ結果）。
   * double のまま足すと 0.7 + 0.105 が 0.8049999999999999 になり、小数2桁の書式で 0.81 でなく 0.80 と表示されるため
   * （書式で桁数を決めても、丸める前の値がすでにずれているので直らない）。
   */
  public static double sumOf(List<Map<String, Object>> rows, String field) {
    BigDecimal total = BigDecimal.ZERO;
    for (Map<String, Object> row : rows) {
      Object value = row.get(field);
      if (ScalarValues.isFiniteNumber(value)) {
        total = total.add(ScalarValues.toDecimal((Number) value));
      }
    }
    return ScalarValues.toNearestDouble(total);
  }

  /** $page で始まる参照の値。ページを分ける帳票（page のある scope）でだけ値がある。 */
  private static Object pageValue(FieldReference reference, RenderScope scope) {
    RenderScope.PageScope page = scope.page();
    if (page == null) {
      return null;
    }
    return switch (reference.kind()) {
      case PAGE_NUMBER -> page.number();
      case PAGE_COUNT -> page.count();
      case PAGE_IS_LAST -> page.number() == page.count();
      case PAGE_SUM -> sumOf(detailRows(page.rows(), page.list(), scope), reference.field());
      case PAGE_CARRIED_SUM ->
          page.list() == null ? 0.0 : sumBefore(page.list(), reference.field(), page.firstRowIndex(), scope);
      default -> null;
    };
  }

  /**
   * 合計と件数に数える行。一覧に明細の行の条件（detailWhen）があれば、満たす行だけにする。
   * 変換の側で一覧に入れた小計・見出しの行を、頁計・繰越・合計に二重に数えないため。
   */
  private static List<Map<String, Object>> detailRows(
      List<Map<String, Object>> rows, String list, RenderScope scope) {
    JsonObject condition = list == null ? null : scope.detailConditions().get(list);
    if (condition == null) {
      return rows;
    }
    return rows.stream().filter(row -> Conditions.evaluateRow(condition, row)).toList();
  }

  private static Object listValue(FieldReference reference, RenderScope scope) {
    String list = reference.name();
    if (reference.kind() == FieldReference.Kind.LIST_SUM) {
      return sumBefore(list, reference.field(), Integer.MAX_VALUE, scope);
    }
    return detailRows(scope.lists().getOrDefault(list, List.of()), list, scope).size();
  }

  /**
   * 一覧の先頭から end 行の手前までの、明細の行の合計（Integer.MAX_VALUE なら一覧の合計、ページの最初の行なら繰越）。
   * 繰越はページごとに前のすべての行を足すので、Paginator が scope に置いた累計（runningTotals）を使う。
   */
  private static double sumBefore(String list, String field, int end, RenderScope scope) {
    List<Map<String, Object>> rows = scope.lists().getOrDefault(list, List.of());
    return scope.runningTotals().sumBefore(rows, scope.detailConditions().get(list), field, end);
  }
}
