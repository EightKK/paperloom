package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.values.RowStyles;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 1つの行で、横に結合するセル（行の書式 rowStyles の mergedCells）。範囲に入る列の値・バーコード・下段は描かない。
 *
 * @param cells 結合するセル。結合のない行では空
 */
record MergedCells(List<MergedCell> cells) {

  /**
   * 結合した1つのセル。列は 0 から数え、endColumn は最後の次。
   *
   * @param spec 結合したセルの指定（field・align・format など）
   * @param pointer 表からその場所への JSON Pointer の続き
   */
  record MergedCell(int column, int endColumn, JsonObject spec, String pointer) {}

  /** 行に使う書式の、横に結合するセル。 */
  static MergedCells of(JsonObject table, Map<String, Object> row) {
    int index = RowStyles.indexOf(table, row);
    if (index < 0) {
      return new MergedCells(List.of());
    }
    List<JsonObject> specs = table.objects("rowStyles").get(index).objects("mergedCells");
    List<MergedCell> cells = new ArrayList<>();
    for (int cell = 0; cell < specs.size(); cell++) {
      JsonObject spec = specs.get(cell);
      String pointer = "/rowStyles/" + index + "/mergedCells/" + cell;
      cells.add(new MergedCell(spec.integer("fromColumn", 1) - 1, spec.integer("toColumn", 1), spec, pointer));
    }
    return new MergedCells(cells);
  }

  /** 結合したセルの範囲に入る列か。 */
  boolean covers(int column) {
    return cells.stream().anyMatch(cell -> cell.column() <= column && column < cell.endColumn());
  }

  /** 列の境（boundary 番目の列の左端）を、結合したセルがまたぐか。 */
  boolean crosses(int boundary) {
    return cells.stream().anyMatch(cell -> cell.column() < boundary && boundary < cell.endColumn());
  }
}
