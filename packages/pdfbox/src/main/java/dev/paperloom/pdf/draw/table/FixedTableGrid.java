package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.ShapeDrawer;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.table.HeaderCells.HeaderCell;
import dev.paperloom.pdf.json.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * 固定行数の表（fixedTable）の罫線（vue の layout/fixed-table-layout.ts と同じ）。セルの枠ではなく独立した線として、
 * セルとバーコードの上に引く。
 */
final class FixedTableGrid {

  private FixedTableGrid() {}

  /** 見出しと行の横線、縦線、段の間の線を、borders の指定のとおりに引く。merged はデータのある行ごとの、結合するセル。 */
  static void draw(
      JsonObject table,
      List<MergedCells> merged,
      Rect area,
      double[] columnXs,
      double headerHeight,
      double rowHeight,
      DrawContext context) {
    String borders = table.string("borders", Defaults.TABLE_BORDERS);
    if ("none".equals(borders)) {
      return;
    }
    Pen pen =
        new Pen(area, table.number("lineMm", Defaults.LINE_MM), table.string("lineColor", Defaults.TABLE_LINE_COLOR), context);
    pen.horizontal(0, area.width(), 0);
    if (headerHeight > 0) {
      pen.horizontal(0, area.width(), headerHeight);
    }
    if (!"outer".equals(borders)) {
      for (int row = 1; row < context.rowsPerPage(); row++) {
        pen.horizontal(0, area.width(), headerHeight + row * rowHeight);
      }
    }
    pen.horizontal(0, area.width(), area.height());
    if (!"outer".equals(borders)) {
      drawHeaderTierLines(table, columnXs, headerHeight, pen);
      drawRowTierLines(table.objects("columns"), merged, columnXs, headerHeight, rowHeight, context.rowsPerPage(), pen);
    }
    if ("horizontal".equals(borders)) {
      return;
    }
    pen.vertical(0, 0, area.height());
    if ("all".equals(borders)) {
      for (int boundary = 1; boundary < columnXs.length - 1; boundary++) {
        drawInnerVertical(columnXs[boundary], gaps(table, merged, boundary, headerHeight, rowHeight), pen);
      }
    }
    pen.vertical(area.width(), 0, area.height());
  }

  /** 表の左上からの位置（mm）で線を引く。 */
  private record Pen(Rect area, double thickness, String color, DrawContext context) {

    void horizontal(double from, double to, double y) {
      ShapeDrawer.gridLine(area.x() + from, area.y() + y, area.x() + to, area.y() + y, thickness, color, context.canvas());
    }

    void vertical(double x, double from, double to) {
      ShapeDrawer.gridLine(area.x() + x, area.y() + from, area.x() + x, area.y() + to, thickness, color, context.canvas());
    }
  }

  /** 見出しの段の間の横線。その段で終わるセルの下にだけ引く。 */
  private static void drawHeaderTierLines(JsonObject table, double[] columnXs, double headerHeight, Pen pen) {
    int rowCount = HeaderCells.rowCount(table);
    List<HeaderCell> cells = headerHeight > 0 ? HeaderCells.of(table) : List.of();
    for (int row = 1; row < rowCount; row++) {
      int end = row;
      Stream<ColumnRun> above =
          cells.stream().filter(cell -> cell.endRow() == end).map(cell -> new ColumnRun(cell.column(), cell.endColumn()));
      for (ColumnRun run : ColumnRun.join(above)) {
        pen.horizontal(columnXs[run.first()], columnXs[run.end()], headerHeight * row / rowCount);
      }
    }
  }

  /** 行の上段と下段の間の横線。下段のある列にだけ引き、結合したセルの範囲に入る列には引かない。 */
  private static void drawRowTierLines(
      List<JsonObject> columns,
      List<MergedCells> merged,
      double[] columnXs,
      double headerHeight,
      double rowHeight,
      int rowsPerPage,
      Pen pen) {
    for (int row = 0; row < rowsPerPage; row++) {
      MergedCells cells = row < merged.size() ? merged.get(row) : new MergedCells(List.of());
      Stream<ColumnRun> tiered =
          IntStream.range(0, columns.size())
              .filter(index -> columns.get(index).has("lower") && !cells.covers(index))
              .mapToObj(index -> new ColumnRun(index, index + 1));
      for (ColumnRun run : ColumnRun.join(tiered)) {
        double y = headerHeight + row * rowHeight + rowHeight / 2;
        pen.horizontal(columnXs[run.first()], columnXs[run.end()], y);
      }
    }
  }

  /** 列の境（boundary 番目の列の左端）を、まとめの見出しと結合したセルがまたぐ範囲の、上端と下端。上から順に返す。 */
  private static List<double[]> gaps(
      JsonObject table, List<MergedCells> merged, int boundary, double headerHeight, double rowHeight) {
    List<double[]> gaps = new ArrayList<>();
    int rowCount = HeaderCells.rowCount(table);
    for (HeaderCell cell : headerHeight > 0 ? HeaderCells.of(table) : List.<HeaderCell>of()) {
      if (cell.column() < boundary && boundary < cell.endColumn()) {
        gaps.add(new double[] {headerHeight * cell.row() / rowCount, headerHeight * cell.endRow() / rowCount});
      }
    }
    for (int row = 0; row < merged.size(); row++) {
      if (merged.get(row).crosses(boundary)) {
        double top = headerHeight + row * rowHeight;
        gaps.add(new double[] {top, top + rowHeight});
      }
    }
    return gaps;
  }

  /** 列の間の縦線。結合したセルの中（gaps）には引かない。 */
  private static void drawInnerVertical(double x, List<double[]> gaps, Pen pen) {
    double top = 0;
    for (double[] gap : gaps) {
      if (gap[0] > top) {
        pen.vertical(x, top, gap[0]);
      }
      top = gap[1];
    }
    if (pen.area().height() > top) {
      pen.vertical(x, top, pen.area().height());
    }
  }
}
