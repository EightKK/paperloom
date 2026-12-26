package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 表の見出しのセルの組み立て（core の definition/table-spans.ts と同じ規則）。まとめの見出し（headerGroups）の段の下に、
 * 列の見出しの1段か、2段の明細の上段・下段を並べる。まとめの見出しがない段は、下にあるセルを上に伸ばして埋める。
 */
final class HeaderCells {

  /** まとめの見出しの揃え。範囲の中央に置く。 */
  private static final String GROUP_ALIGN = "center";

  /**
   * 見出しの1つのセル。行と列は 0 から数え、endRow・endColumn は最後の次。
   *
   * @param spec 見出しを書いたもの（まとめの見出し・列・下段）
   * @param pointer 表からその場所への JSON Pointer の続き
   */
  record HeaderCell(int row, int endRow, int column, int endColumn, JsonObject spec, String pointer) {

    boolean isGroup() {
      return pointer.startsWith("/headerGroups/");
    }

    boolean isLower() {
      return pointer.endsWith("/lower");
    }

    /** 流し込み型の表での揃え。まとめの見出しは中央、列の見出しは headerAlign か、なければ列（下段は lower）の揃え。 */
    String align(JsonObject table) {
      return isGroup()
          ? GROUP_ALIGN
          : table.string("headerAlign", spec.string("align", Defaults.HORIZONTAL_ALIGN));
    }
  }

  private HeaderCells() {}

  /** 見出しの段の数。 */
  static int rowCount(JsonObject table) {
    boolean twoTier = table.objects("columns").stream().anyMatch(column -> column.has("lower"));
    return tiers(table).size() + (twoTier ? 2 : 1);
  }

  /** 見出しのセルを、まとめの見出し（上の段から、定義に書いた順）、列の見出し（列の順。下段は上段の次）の順に返す。 */
  static List<HeaderCell> of(JsonObject table) {
    List<JsonObject> columns = table.objects("columns");
    int rowCount = rowCount(table);
    int[] tops = new int[columns.size()];
    List<HeaderCell> cells = new ArrayList<>();
    List<List<JsonObject>> tiers = tiers(table);
    for (int tier = 0; tier < tiers.size(); tier++) {
      for (int index = 0; index < tiers.get(tier).size(); index++) {
        JsonObject group = tiers.get(tier).get(index);
        int column = group.integer("fromColumn", 1) - 1;
        int end = group.integer("toColumn", 1);
        cells.add(new HeaderCell(tops[column], tier + 1, column, end, group, "/headerGroups/" + tier + "/" + index));
        Arrays.fill(tops, column, end, tier + 1);
      }
    }
    for (int index = 0; index < columns.size(); index++) {
      JsonObject column = columns.get(index);
      String pointer = "/columns/" + index;
      int endRow = column.has("lower") ? rowCount - 1 : rowCount;
      cells.add(new HeaderCell(tops[index], endRow, index, index + 1, column, pointer));
      if (column.has("lower")) {
        cells.add(new HeaderCell(rowCount - 1, rowCount, index, index + 1, column.object("lower"), pointer + "/lower"));
      }
    }
    return cells;
  }

  private static List<List<JsonObject>> tiers(JsonObject table) {
    return table.objectLists("headerGroups");
  }
}
