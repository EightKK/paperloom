package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.values.ComponentText;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 固定行数の表（fixedTable）の、ページの行ごと・列ごとの表示の文字と、hideRepeated で表示しないセル
 * （vue の layout/fixed-table-body.ts と同じ）。
 */
final class FixedTableBody {

  private FixedTableBody() {}

  /** ページの行を、描く行の並びにする。 */
  static List<Row> of(JsonObject table, List<Map<String, Object>> rows, DrawContext context) {
    List<JsonObject> columns = table.objects("columns");
    List<List<CellTexts>> texts = bodyTexts(columns, rows, context);
    List<MergedCells> merged = rows.stream().map(row -> MergedCells.of(table, row)).toList();
    boolean[][] hidden = hiddenCells(columns, texts, merged);
    List<Row> result = new ArrayList<>();
    for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
      result.add(new Row(rows.get(rowIndex), texts.get(rowIndex), hidden[rowIndex], merged.get(rowIndex)));
    }
    return result;
  }

  /**
   * 描く1行。
   *
   * @param data 一覧の行の値
   * @param texts 列ごとの表示の文字（バーコードの列の上段は、バーコードにする値）
   * @param hidden 列ごとの、hideRepeated で表示しないか（上段と下段をまとめて隠す）
   * @param merged 横に結合するセル
   */
  record Row(Map<String, Object> data, List<CellTexts> texts, boolean[] hidden, MergedCells merged) {}

  /** 列の1つの行の表示の文字。lower は下段のない列では null。 */
  record CellTexts(String upper, String lower) {}

  /** 行ごと・列ごとの表示の文字。バーコードの列の上段は format だけを当てた値。下段はいつも文字。 */
  private static List<List<CellTexts>> bodyTexts(
      List<JsonObject> columns, List<Map<String, Object>> rows, DrawContext context) {
    List<List<CellTexts>> texts = new ArrayList<>();
    for (Map<String, Object> row : rows) {
      List<CellTexts> cells = new ArrayList<>();
      for (JsonObject column : columns) {
        String upper =
            column.has("barcode")
                ? ComponentText.cellBarcodeValueOf(column, row, context.formats())
                : ComponentText.cellTextOf(column, row, context.formats());
        String lower = column.has("lower") ? ComponentText.cellTextOf(column.object("lower"), row, context.formats()) : null;
        cells.add(new CellTexts(upper, lower));
      }
      texts.add(cells);
    }
    return texts;
  }

  /** hideRepeated で表示しないセル（core の findRepeatedCells と同じ規則。下段のある列は上段と下段の組で比べる）。 */
  private static boolean[][] hiddenCells(
      List<JsonObject> columns, List<List<CellTexts>> texts, List<MergedCells> merged) {
    boolean[] flags = new boolean[columns.size()];
    for (int index = 0; index < flags.length; index++) {
      flags[index] = columns.get(index).bool("hideRepeated", false);
    }
    List<List<List<String>>> parts = new ArrayList<>();
    for (int rowIndex = 0; rowIndex < texts.size(); rowIndex++) {
      List<List<String>> cells = new ArrayList<>();
      for (int index = 0; index < columns.size(); index++) {
        CellTexts cell = texts.get(rowIndex).get(index);
        List<String> tiers =
            cell.lower() == null ? List.of(cell.upper()) : List.of(cell.upper(), cell.lower());
        // 結合したセルの範囲に入る列は、値を描かない。
        cells.add(merged.get(rowIndex).covers(index) ? null : tiers);
      }
      parts.add(cells);
    }
    return RepeatedCells.find(flags, parts);
  }
}
