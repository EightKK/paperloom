package dev.paperloom.pdf.values;

import dev.paperloom.pdf.json.JsonObject;
import java.util.List;
import java.util.Map;

/**
 * 表の行に使う書式（rowStyles）を選ぶ。上から順に確かめ、最初に条件を満たしたものだけを使う。
 * core の values/row-style.ts と同じ規則。
 */
public final class RowStyles {

  private RowStyles() {}

  /** 表（table・fixedTable）の行の書式。行の書式がない・どれも満たさないときは null。 */
  public static JsonObject find(JsonObject table, Map<String, Object> row) {
    return table.has("rowStyles") ? find(table.objects("rowStyles"), row) : null;
  }

  /** 行が最初に満たす書式の番号。行の書式がない・どれも満たさないときは -1。 */
  public static int indexOf(JsonObject table, Map<String, Object> row) {
    List<JsonObject> rowStyles = table.objects("rowStyles");
    for (int index = 0; index < rowStyles.size(); index++) {
      if (Conditions.evaluateRow(rowStyles.get(index).object("when"), row)) {
        return index;
      }
    }
    return -1;
  }

  /** 書式の一覧から、行が最初に満たすものを返す。どれも満たさないときは null。 */
  public static JsonObject find(List<JsonObject> rowStyles, Map<String, Object> row) {
    for (JsonObject style : rowStyles) {
      if (Conditions.evaluateRow(style.object("when"), row)) {
        return style;
      }
    }
    return null;
  }
}
