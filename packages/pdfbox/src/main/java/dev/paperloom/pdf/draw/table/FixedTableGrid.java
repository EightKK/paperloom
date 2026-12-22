package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.ShapeDrawer;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.json.JsonObject;
import java.util.ArrayList;
import java.util.List;

/**
 * 固定行数の表（fixedTable）の罫線（vue の layout/fixed-table-layout.ts と同じ）。セルの枠ではなく独立した線として、
 * セルとバーコードの上に引く。
 */
final class FixedTableGrid {

  private FixedTableGrid() {}

  /** 見出しと行の横線、縦線、2段の明細の段の間の線を、borders の指定のとおりに引く。 */
  static void draw(
      JsonObject table,
      List<JsonObject> columns,
      Rect area,
      double[] columnXs,
      double headerHeight,
      double rowHeight,
      DrawContext context) {
    double thickness = table.number("lineMm", Defaults.LINE_MM);
    String color = table.string("lineColor", Defaults.TABLE_LINE_COLOR);
    List<Double> horizontal = new ArrayList<>();
    horizontal.add(0.0);
    if (headerHeight > 0) {
      horizontal.add(headerHeight);
    }
    for (int row = 1; row < context.rowsPerPage(); row++) {
      horizontal.add(headerHeight + row * rowHeight);
    }
    horizontal.add(area.height());
    List<Double> vertical = new ArrayList<>();
    for (double x : columnXs) {
      vertical.add(x);
    }
    String borders = table.string("borders", Defaults.TABLE_BORDERS);
    if ("outer".equals(borders)) {
      horizontal = headerHeight > 0 ? List.of(0.0, headerHeight, area.height()) : List.of(0.0, area.height());
      vertical = List.of(0.0, area.width());
    }
    if ("none".equals(borders)) {
      return;
    }
    for (double y : horizontal) {
      ShapeDrawer.gridLine(area.x(), area.y() + y, area.right(), area.y() + y, thickness, color, context.canvas());
    }
    if (!"outer".equals(borders)) {
      drawTierLines(columns, area, columnXs, headerHeight, rowHeight, thickness, color, context);
    }
    if ("horizontal".equals(borders)) {
      return;
    }
    for (double x : vertical) {
      ShapeDrawer.gridLine(area.x() + x, area.y(), area.x() + x, area.bottom(), thickness, color, context.canvas());
    }
  }

  /**
   * 上段と下段の間の横線。見出しと各行の高さの半分に、下段のある列が続く範囲ごとに1本ずつ引く
   * （隣り合う列の線を継ぎ目なく引くため）。
   */
  private static void drawTierLines(
      List<JsonObject> columns,
      Rect area,
      double[] columnXs,
      double headerHeight,
      double rowHeight,
      double thickness,
      String color,
      DrawContext context) {
    List<Double> tiers = new ArrayList<>();
    if (headerHeight > 0) {
      tiers.add(headerHeight / 2);
    }
    for (int row = 0; row < context.rowsPerPage(); row++) {
      tiers.add(headerHeight + row * rowHeight + rowHeight / 2);
    }
    for (LowerColumnRun run : LowerColumnRun.of(columns)) {
      for (double y : tiers) {
        ShapeDrawer.gridLine(
            area.x() + columnXs[run.first()], area.y() + y, area.x() + columnXs[run.end()], area.y() + y, thickness, color, context.canvas());
      }
    }
  }
}
