package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextFitter;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.values.RowStyles;
import dev.paperloom.pdf.values.ValueFormatter;
import dev.paperloom.pdf.values.ValueResolver;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 固定行数の表（fixedTable）を描く。
 * 罫線はセルの枠ではなく独立した線として、セルとバーコードの上に描く。
 *
 * <p>2段の明細（下段 lower のある列）では、見出しと行をそれぞれ半分の高さの上段・下段に分け、段の間の横線を
 * 下段のある列にだけ引く（vue の layout/fixed-table-layout.ts と同じ）。下段のない列は上下2段をつないだ1つのセルになる。
 */
final class FixedTableDrawer {

  /** セルの文字の行の高さ（文字の大きさに対する倍率）。 */
  private static final double CELL_LINE_HEIGHT = 1.15;
  /** バーコードとセルの縁の間隔（mm）。1次元バーコードは読み取りに要る余白を取る。 */
  private static final double LINEAR_INSET_X = 2;
  private static final double SQUARE_INSET_X = 0.8;
  private static final double INSET_Y = 0.8;

  private FixedTableDrawer() {}

  static void draw(JsonObject table, Rect parent, DrawContext context) {
    List<JsonObject> columns = table.objects("columns");
    double headerHeight = table.number("headerHeightMm", Defaults.FIXED_TABLE_HEADER_HEIGHT_MM);
    double rowHeight = table.number("rowHeightMm");
    double[] columnXs = new double[columns.size() + 1];
    for (int index = 0; index < columns.size(); index++) {
      columnXs[index + 1] = columnXs[index] + columns.get(index).number("widthMm");
    }
    Rect area =
        parent.child(
            table.number("xMm"),
            table.number("yMm"),
            columnXs[columns.size()],
            headerHeight + rowHeight * context.rowsPerPage());
    if (table.has("headerFill") && headerHeight > 0) {
      context.canvas().fillRect(area.withHeight(headerHeight), table.string("headerFill"));
    }
    double fontPt = table.number("fontPt", Defaults.TABLE_FONT_PT);
    if (headerHeight > 0) {
      drawHeader(table, columns, columnXs, area, headerHeight, table.number("headerFontPt", fontPt), context);
    }
    List<Map<String, Object>> rows =
        context.scope().page() == null ? List.of() : context.scope().page().rows();
    List<List<CellTexts>> texts = bodyTexts(columns, rows, context);
    boolean[][] hidden = hiddenCells(columns, texts);
    for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
      Row row = new Row(rows.get(rowIndex), texts.get(rowIndex), hidden[rowIndex]);
      drawRow(table, columns, columnXs, area, headerHeight + rowIndex * rowHeight, row, context);
    }
    drawGrid(table, columns, area, columnXs, headerHeight, rowHeight, context);
  }

  /**
   * 描く1行。
   *
   * @param data 一覧の行の値
   * @param texts 列ごとの表示の文字（バーコードの列の上段は、バーコードにする値）
   * @param hidden 列ごとの、hideRepeated で表示しないか（上段と下段をまとめて隠す）
   */
  private record Row(Map<String, Object> data, List<CellTexts> texts, boolean[] hidden) {}

  /** 列の1つの行の表示の文字。lower は下段のない列では null。 */
  private record CellTexts(String upper, String lower) {}

  /** 行ごと・列ごとの表示の文字。バーコードの列の上段は format だけを当てた値。下段はいつも文字。 */
  private static List<List<CellTexts>> bodyTexts(
      List<JsonObject> columns, List<Map<String, Object>> rows, DrawContext context) {
    List<List<CellTexts>> texts = new ArrayList<>();
    for (Map<String, Object> row : rows) {
      List<CellTexts> cells = new ArrayList<>();
      for (JsonObject column : columns) {
        Object value = ValueResolver.rowValue(row, column.string("field"));
        String upper =
            column.has("barcode")
                ? ValueFormatter.formatOnly(value, column.raw("format"), context.formats())
                : ValueFormatter.format(value, column, context.formats());
        String lower = null;
        if (column.has("lower")) {
          JsonObject cell = column.object("lower");
          lower = ValueFormatter.format(ValueResolver.rowValue(row, cell.string("field")), cell, context.formats());
        }
        cells.add(new CellTexts(upper, lower));
      }
      texts.add(cells);
    }
    return texts;
  }

  /** hideRepeated で表示しないセル（core の findRepeatedCells と同じ規則。下段のある列は上段と下段の組で比べる）。 */
  private static boolean[][] hiddenCells(List<JsonObject> columns, List<List<CellTexts>> texts) {
    boolean[] flags = new boolean[columns.size()];
    for (int index = 0; index < flags.length; index++) {
      flags[index] = columns.get(index).bool("hideRepeated", false);
    }
    List<List<List<String>>> parts = new ArrayList<>();
    for (List<CellTexts> row : texts) {
      parts.add(row.stream().map(cell -> cell.lower() == null ? List.of(cell.upper()) : List.of(cell.upper(), cell.lower())).toList());
    }
    return RepeatedCells.find(flags, parts);
  }

  /** 列の上段の高さ。下段のある列は、行（見出し）の高さの半分。 */
  private static double upperHeight(JsonObject column, double height) {
    return column.has("lower") ? height / 2 : height;
  }

  /** データのある1行。行の書式（rowStyles）があれば、背景を敷いてから文字の色と太さを変える。 */
  private static void drawRow(
      JsonObject table,
      List<JsonObject> columns,
      double[] columnXs,
      Rect area,
      double top,
      Row row,
      DrawContext context) {
    double rowHeight = table.number("rowHeightMm");
    JsonObject rowStyle = RowStyles.find(table, row.data());
    if (rowStyle != null && rowStyle.has("fill")) {
      context.canvas().fillRect(area.child(0, top, area.width(), rowHeight), rowStyle.string("fill"));
    }
    boolean bold = rowStyle != null && rowStyle.bool("bold", false);
    String color = rowStyle == null ? null : rowStyle.string("color", null);
    TextStyle style =
        new TextStyle(context.fontOf(table), bold, table.number("fontPt", Defaults.TABLE_FONT_PT), CELL_LINE_HEIGHT, 0);
    for (int columnIndex = 0; columnIndex < columns.size(); columnIndex++) {
      if (row.hidden()[columnIndex]) {
        continue;
      }
      JsonObject column = columns.get(columnIndex);
      double width = column.number("widthMm");
      double upperHeight = upperHeight(column, rowHeight);
      Rect cell = area.child(columnXs[columnIndex], top, width, upperHeight);
      CellTexts texts = row.texts().get(columnIndex);
      if (column.has("barcode")) {
        drawBarcode(column, texts.upper(), cell, context);
      } else {
        drawCell(texts.upper(), style, column.string("align", Defaults.HORIZONTAL_ALIGN), column.string("fit", Defaults.FIXED_TABLE_CELL_FIT), cell, color, context);
      }
      if (column.has("lower")) {
        JsonObject lower = column.object("lower");
        Rect lowerCell = area.child(columnXs[columnIndex], top + upperHeight, width, rowHeight - upperHeight);
        drawCell(texts.lower(), style, lower.string("align", Defaults.HORIZONTAL_ALIGN), lower.string("fit", Defaults.FIXED_TABLE_CELL_FIT), lowerCell, color, context);
      }
    }
  }

  private static void drawHeader(
      JsonObject table,
      List<JsonObject> columns,
      double[] columnXs,
      Rect area,
      double headerHeight,
      double headerFontPt,
      DrawContext context) {
    TextStyle style = new TextStyle(context.fontOf(table), true, headerFontPt, CELL_LINE_HEIGHT, 0);
    String color = table.string("headerColor", null);
    for (int index = 0; index < columns.size(); index++) {
      JsonObject column = columns.get(index);
      double width = column.number("widthMm");
      double upperHeight = upperHeight(column, headerHeight);
      String label = ValueResolver.resolveLabel(column.string("header"), context.texts());
      drawCell(label, style, "center", "shrink", area.child(columnXs[index], 0, width, upperHeight), color, context);
      if (column.has("lower")) {
        String lowerLabel = ValueResolver.resolveLabel(column.object("lower").string("header"), context.texts());
        Rect lowerCell = area.child(columnXs[index], upperHeight, width, headerHeight - upperHeight);
        drawCell(lowerLabel, style, "center", "shrink", lowerCell, color, context);
      }
    }
  }

  /**
   * セルの文字。左右に余白を取り、縦は中央に置く。shrink なら余白の内側に収まるまで縮め、wrapShrink なら
   * 折り返してから収まるまで縮める。
   */
  private static void drawCell(
      String text, TextStyle style, String align, String fit, Rect cell, String color, DrawContext context) {
    if (text.isEmpty()) {
      return;
    }
    double padding = Defaults.TABLE_CELL_PADDING_MM;
    double innerWidthPx = Units.mmToPx(Math.max(cell.width() - padding * 2, 0));
    TextBlock block =
        switch (fit) {
          case "shrink" ->
              TextFitter.shrink(
                  text,
                  style,
                  Defaults.SHRINK_MIN_FONT_PT,
                  context.fonts(),
                  innerWidthPx,
                  Units.mmToPx(cell.height()),
                  align);
          // 折り返したうえで、セルに収まるまで縮める（core の CellText の wrapShrink と同じ）。
          case "wrapShrink" ->
              TextFitter.shrink(
                  size -> TextBlock.layout(text, size, context.fonts(), innerWidthPx, true, align),
                  style,
                  Defaults.SHRINK_MIN_FONT_PT,
                  innerWidthPx,
                  Units.mmToPx(cell.height()));
          default -> TextBlock.layout(text, style, context.fonts(), innerWidthPx, false, align);
        };
    double offsetPx = TextDrawer.verticalOffsetPx("middle", cell.height(), block);
    Canvas canvas = context.canvas();
    canvas.save();
    canvas.clip(cell);
    TextPainter.paint(
        context, block, cell.x() + padding, cell.y(), offsetPx, color == null ? Defaults.TEXT_COLOR : color);
    canvas.restore();
  }

  /** 列の値をバーコードで描く。値（format だけを当てたもの）が空の行には描かない。 */
  private static void drawBarcode(JsonObject column, String text, Rect cell, DrawContext context) {
    if (text.isEmpty()) {
      return;
    }
    JsonObject spec = column.object("barcode");
    boolean square = BarcodeDrawer.isTwoDimensional(spec.string("symbology"));
    double insetX = square ? SQUARE_INSET_X : LINEAR_INSET_X;
    Rect inner =
        new Rect(
            cell.x() + insetX,
            cell.y() + INSET_Y,
            cell.width() - insetX * 2,
            cell.height() - INSET_Y * 2);
    BarcodeDrawer.draw(spec, text, inner, context);
  }

  private static void drawGrid(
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
    for (int start = 0; start < columns.size(); start++) {
      if (!columns.get(start).has("lower")) {
        continue;
      }
      int end = start;
      while (end + 1 < columns.size() && columns.get(end + 1).has("lower")) {
        end++;
      }
      for (double y : tiers) {
        ShapeDrawer.gridLine(
            area.x() + columnXs[start], area.y() + y, area.x() + columnXs[end + 1], area.y() + y, thickness, color, context.canvas());
      }
      start = end;
    }
  }
}
