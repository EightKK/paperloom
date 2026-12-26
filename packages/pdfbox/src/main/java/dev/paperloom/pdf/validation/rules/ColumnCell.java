package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import java.util.ArrayList;
import java.util.List;

/**
 * 表の列の段（上段＝列そのもの、下段＝lower）と、その場所。
 *
 * @param cell 段の項目（header・field・format など）
 * @param path 段の場所（例：/body/children/1/columns/0/lower）
 */
record ColumnCell(JsonObject cell, String path) {

  /**
   * 表のすべての列の段を、列の順に、列の中は上段・下段の順に並べる（core の definition/table-columns.ts の
   * tableCellsOf と同じ順）。
   *
   * @param path 表の場所
   */
  static List<ColumnCell> allOf(JsonObject table, String path) {
    List<ColumnCell> cells = new ArrayList<>();
    List<JsonObject> columns = table.objects("columns");
    for (int index = 0; index < columns.size(); index++) {
      JsonObject column = columns.get(index);
      String columnPath = path + "/columns/" + index;
      cells.add(new ColumnCell(column, columnPath));
      if (column.has("lower")) {
        cells.add(new ColumnCell(column.object("lower"), columnPath + "/lower"));
      }
    }
    return cells;
  }

  /** 行の書式で横に結合したセル（core の mergedCellsOf と同じ順）。 */
  static List<ColumnCell> mergedOf(JsonObject table, String path) {
    List<ColumnCell> cells = new ArrayList<>();
    List<JsonObject> styles = table.objects("rowStyles");
    for (int style = 0; style < styles.size(); style++) {
      List<JsonObject> merged =
          styles.get(style).objects("mergedCells");
      for (int index = 0; index < merged.size(); index++) {
        cells.add(new ColumnCell(merged.get(index), path + "/rowStyles/" + style + "/mergedCells/" + index));
      }
    }
    return cells;
  }

  /** まとめの見出し。上の段から、定義に書いた順。 */
  static List<List<ColumnCell>> headerGroupsOf(JsonObject table, String path) {
    List<List<ColumnCell>> result = new ArrayList<>();
    List<List<JsonObject>> tiers = table.objectLists("headerGroups");
    for (int tier = 0; tier < tiers.size(); tier++) {
      List<ColumnCell> groups = new ArrayList<>();
      for (int index = 0; index < tiers.get(tier).size(); index++) {
        groups.add(new ColumnCell(tiers.get(tier).get(index), path + "/headerGroups/" + tier + "/" + index));
      }
      result.add(groups);
    }
    return result;
  }

  /** 表のすべての列の段と、グループの見出しと、横に結合したセル（core の rowTextPartsOf と同じ）。行の値の書式を見る処理で使う。 */
  static List<ColumnCell> textPartsOf(JsonObject table, String path) {
    List<ColumnCell> parts = allOf(table, path);
    if (table.has("group")) {
      parts.add(new ColumnCell(table.object("group").object("header"), path + "/group/header"));
    }
    parts.addAll(mergedOf(table, path));
    return parts;
  }
}
