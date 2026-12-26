package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.ComponentPaths;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.barcode.BarcodeDrawer;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.table.HeaderCells.HeaderCell;
import dev.paperloom.pdf.draw.table.MergedCells.MergedCell;
import dev.paperloom.pdf.draw.text.TextDrawer;
import dev.paperloom.pdf.draw.text.TextPainter;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextFitter;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.trace.TraceEntry.HiddenReason;
import dev.paperloom.pdf.values.ComponentText;
import dev.paperloom.pdf.values.RowStyles;
import dev.paperloom.pdf.values.ValueResolver;
import java.util.List;
import java.util.Map;

/**
 * 固定行数の表（fixedTable）を描く。
 * 罫線はセルの枠ではなく独立した線として、セルとバーコードの上に描く（{@link FixedTableGrid}）。行ごとの表示の文字と
 * 隠すセルは {@link FixedTableBody} が決める。
 *
 * <p>2段の明細（下段 lower のある列）では、行を半分の高さの上段・下段に分け、段の間の横線を下段のある列にだけ
 * 引く（vue の layout/fixed-table-layout.ts と同じ）。下段のない列は上下2段をつないだ1つのセルになる。見出しは、まとめの
 * 見出し（headerGroups）も含めた段の数で、高さを等しく分ける（{@link HeaderCells}）。
 */
public final class FixedTableDrawer {

  /** セルの文字の行の高さ（文字の大きさに対する倍率）。 */
  private static final double CELL_LINE_HEIGHT = 1.15;
  /**
   * バーコードとセルの縁の間隔（mm。vue の layout/fixed-table-barcodes.ts の BARCODE_INSET_MM と同じ）。
   * 1次元バーコードは、読み取りに要る左右の余白を取る。
   */
  private static final double LINEAR_BARCODE_INSET_X_MM = 2;
  private static final double SQUARE_BARCODE_INSET_X_MM = 0.8;
  private static final double BARCODE_INSET_Y_MM = 0.8;

  private FixedTableDrawer() {}

  /** @param path 表の場所（列の文字やバーコードが描けないときに、その列の場所を知らせる） */
  public static void draw(JsonObject table, String path, Rect parent, DrawContext context) {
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
    context.checkPageBounds(path, area);
    context.trace().component(table, path, area);
    if (table.has("headerFill") && headerHeight > 0) {
      context.canvas().fillRect(area.withHeight(headerHeight), table.string("headerFill"));
    }
    double fontPt = table.number("fontPt", Defaults.TABLE_FONT_PT);
    if (headerHeight > 0) {
      drawHeader(table, path, columnXs, area, headerHeight, table.number("headerFontPt", fontPt), context);
    }
    List<Map<String, Object>> rows =
        context.scope().page() == null ? List.of() : context.scope().page().rows();
    List<FixedTableBody.Row> body = FixedTableBody.of(table, rows, context);
    int firstRowIndex = context.scope().page() == null ? 0 : context.scope().page().firstRowIndex();
    for (int rowIndex = 0; rowIndex < body.size(); rowIndex++) {
      double top = headerHeight + rowIndex * rowHeight;
      traceHiddenCells(table, path, columns, firstRowIndex + rowIndex, body.get(rowIndex), context);
      drawRow(table, path, columns, columnXs, area, top, firstRowIndex + rowIndex, body.get(rowIndex), context);
    }
    List<MergedCells> merged = body.stream().map(FixedTableBody.Row::merged).toList();
    FixedTableGrid.draw(table, merged, area, columnXs, headerHeight, rowHeight, context);
  }

  /** 列の上段の高さ。下段のある列は、行の高さの半分。 */
  private static double upperHeight(JsonObject column, double height) {
    return column.has("lower") ? height / 2 : height;
  }

  /** データのある1行。行の書式（rowStyles）があれば、背景を敷いてから文字の色と太さを変える。 */
  private static void drawRow(
      JsonObject table,
      String path,
      List<JsonObject> columns,
      double[] columnXs,
      Rect area,
      double top,
      int rowIndex,
      FixedTableBody.Row row,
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
      if (row.hidden()[columnIndex] || row.merged().covers(columnIndex)) {
        continue;
      }
      JsonObject column = columns.get(columnIndex);
      double width = column.number("widthMm");
      double upperHeight = upperHeight(column, rowHeight);
      Rect cell = area.child(columnXs[columnIndex], top, width, upperHeight);
      FixedTableBody.CellTexts texts = row.texts().get(columnIndex);
      String columnPath = ComponentPaths.column(path, columnIndex);
      if (column.has("barcode")) {
        Rect inner = barcodeArea(column, cell);
        if (!texts.upper().isEmpty()) {
          context.trace().cell(table, columnPath, rowIndex, row.data(), column.string("field"), inner);
          BarcodeDrawer.draw(column.object("barcode"), texts.upper(), columnPath, inner, context);
        }
      } else {
        context.trace().cell(table, columnPath, rowIndex, row.data(), column.string("field"), cell);
        drawCell(columnPath, texts.upper(), style, column.string("align", Defaults.HORIZONTAL_ALIGN), column.string("fit", Defaults.FIXED_TABLE_CELL_FIT), cell, color, context);
      }
      if (column.has("lower")) {
        JsonObject lower = column.object("lower");
        Rect lowerCell = area.child(columnXs[columnIndex], top + upperHeight, width, rowHeight - upperHeight);
        context
            .trace()
            .cell(table, ComponentPaths.lower(columnPath), rowIndex, row.data(), lower.string("field"), lowerCell);
        drawCell(columnPath, texts.lower(), style, lower.string("align", Defaults.HORIZONTAL_ALIGN), lower.string("fit", Defaults.FIXED_TABLE_CELL_FIT), lowerCell, color, context);
      }
    }
    for (MergedCell merged : row.merged().cells()) {
      JsonObject spec = merged.spec();
      double left = columnXs[merged.column()];
      Rect cell = area.child(left, top, columnXs[merged.endColumn()] - left, rowHeight);
      String cellPath = path + merged.pointer();
      String text = ComponentText.cellTextOf(spec, row.data(), context.formats());
      context.trace().cell(table, cellPath, rowIndex, row.data(), spec.string("field"), cell);
      drawCell(cellPath, text, style, spec.string("align", Defaults.HORIZONTAL_ALIGN), spec.string("fit", Defaults.FIXED_TABLE_CELL_FIT), cell, color, context);
    }
  }

  /** 見出しのセル（まとめの見出し・列の見出し・下段の見出し）。高さは、段の数で等しく分ける。 */
  private static void drawHeader(
      JsonObject table,
      String path,
      double[] columnXs,
      Rect area,
      double headerHeight,
      double headerFontPt,
      DrawContext context) {
    TextStyle style = new TextStyle(context.fontOf(table), true, headerFontPt, CELL_LINE_HEIGHT, 0);
    String color = table.string("headerColor", null);
    int rowCount = HeaderCells.rowCount(table);
    for (HeaderCell header : HeaderCells.of(table)) {
      double left = columnXs[header.column()];
      double top = headerHeight * header.row() / rowCount;
      double height = headerHeight * header.endRow() / rowCount - top;
      Rect cell = area.child(left, top, columnXs[header.endColumn()] - left, height);
      context.trace().part("headerCell", ComponentPaths.header(path + header.pointer()), table, cell);
      String label = ValueResolver.resolveLabel(header.spec().string("header"), context.texts());
      // 下段の見出しの描けない文字は、列の場所で知らせる。
      String textPath = header.isGroup() ? path + header.pointer() : ComponentPaths.column(path, header.column());
      drawCell(textPath, label, style, "center", "shrink", cell, color, context);
    }
  }

  /**
   * セルの文字。左右に余白を取り、縦は中央に置く。shrink なら余白の内側に収まるまで縮め、wrapShrink なら
   * 折り返してから収まるまで縮める。
   */
  private static void drawCell(
      String path, String text, TextStyle style, String align, String fit, Rect cell, String color, DrawContext context) {
    double padding = Defaults.TABLE_CELL_PADDING_MM;
    double innerWidthPx = Units.mmToPx(Math.max(cell.width() - padding * 2, 0));
    TextFitter.Layout layout = (size, wrap) -> TextBlock.layout(text, size, context.fonts(), innerWidthPx, wrap, align);
    // 縮めるセルは text 部品と同じ（wrapShrink は折り返してから縮める。core の CellText と同じ）。縮めないセル（clip）は
    // 折り返さない（fixedTable のセルの fit に wrap はない）。
    TextBlock block =
        "shrink".equals(fit) || "wrapShrink".equals(fit)
            ? TextFitter.fit(fit, layout, style, Defaults.SHRINK_MIN_FONT_PT, innerWidthPx, Units.mmToPx(cell.height()))
            : layout.layout(style, false);
    context.trace().text(text, block);
    if (!"clip".equals(fit)) {
      context.trace().textOverflow(block, innerWidthPx, Units.mmToPx(cell.height()), false);
    }
    if (text.isEmpty()) {
      return;
    }
    double offsetPx = TextDrawer.verticalOffsetPx("middle", cell.height(), block);
    Canvas canvas = context.canvas();
    canvas.save();
    canvas.clip(cell);
    TextPainter.paint(
        context, path, block, cell.x() + padding, cell.y(), offsetPx, color == null ? Defaults.TEXT_COLOR : color);
    canvas.restore();
  }

  /** 列のバーコードを描く枠。セルの縁から、読み取りに要る余白を空ける。 */
  private static Rect barcodeArea(JsonObject column, Rect cell) {
    boolean square = Barcodes.isTwoDimensional(column.object("barcode").string("symbology"));
    double insetX = square ? SQUARE_BARCODE_INSET_X_MM : LINEAR_BARCODE_INSET_X_MM;
    return new Rect(
        cell.x() + insetX,
        cell.y() + BARCODE_INSET_Y_MM,
        cell.width() - insetX * 2,
        cell.height() - BARCODE_INSET_Y_MM * 2);
  }

  /** 描かないセル（hideRepeated で隠したセル、横に結合したセルの範囲に入る列、値が空のバーコード）を記録する。 */
  private static void traceHiddenCells(
      JsonObject table, String path, List<JsonObject> columns, int rowIndex, FixedTableBody.Row row, DrawContext context) {
    for (int index = 0; index < columns.size(); index++) {
      JsonObject column = columns.get(index);
      String columnPath = ComponentPaths.column(path, index);
      boolean isMerged = row.merged().covers(index);
      boolean isSkipped = isMerged || row.hidden()[index];
      HiddenReason skipped = isMerged ? HiddenReason.MERGED : HiddenReason.REPEATED;
      boolean isEmptyBarcode = column.has("barcode") && row.texts().get(index).upper().isEmpty();
      if (isSkipped || isEmptyBarcode) {
        HiddenReason reason = isSkipped ? skipped : HiddenReason.EMPTY_VALUE;
        context.trace().hiddenCell(table, columnPath, rowIndex, row.data(), column.string("field"), reason);
      }
      if (isSkipped && column.has("lower")) {
        String field = column.object("lower").string("field");
        context
            .trace()
            .hiddenCell(table, ComponentPaths.lower(columnPath), rowIndex, row.data(), field, skipped);
      }
    }
  }
}
