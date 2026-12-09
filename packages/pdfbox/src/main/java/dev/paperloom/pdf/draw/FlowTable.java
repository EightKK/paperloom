package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.FlowTableCells.Cell;
import dev.paperloom.pdf.draw.FlowTableCells.Tier;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.Units;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 流し込み型の表（table）の並べ方と描き方。HTML の表（border-collapse）と同じ規則で大きさを決める。
 *
 * <ul>
 *   <li>列の幅は weight の比で表の幅を分ける（{@link FlowTableGrid}）
 *   <li>セルは上下左右に cellPaddingMm の余白を取り、文字は折り返して上に揃える（{@link FlowTableCells}）
 *   <li>罫線の太さは px（1/96 インチ）の整数に丸める（1px 未満は 1px。Chrome の印刷と同じ）
 *   <li>行の途中では改ページしない。改ページしたら見出しの行を繰り返す
 *   <li>2段の明細（下段 lower のある列がある表）では、見出しと1件の行を上段と下段に分ける（{@link FlowTableRows}）。
 *       1件の途中では改ページしない
 * </ul>
 *
 * 長さはすべて px（LayoutUnit の 1/64 px に切り捨てた値）。
 */
final class FlowTable {

  private final JsonObject table;
  private final List<JsonObject> columns;
  private final FlowTableGrid grid;
  private final FlowTableRow header;
  private final List<FlowTableRow> rows = new ArrayList<>();

  FlowTable(JsonObject table, double widthPx, DrawContext context) {
    this.table = table;
    this.columns = table.objects("columns");
    this.grid = new FlowTableGrid(table, columns, widthPx);
    FlowTableRows layout = new FlowTableRows(table, columns, grid, new FlowTableCells(table, columns, grid, context));
    this.header = layout.header();
    List<Map<String, Object>> data = context.scope().lists().getOrDefault(table.string("source"), List.of());
    for (int index = 0; index < data.size(); index++) {
      rows.add(layout.body(data.get(index), index == 0, index == data.size() - 1));
    }
    if (data.isEmpty() && table.has("emptyText")) {
      rows.add(layout.empty());
    }
  }

  double headerHeightPx() {
    return header.heightPx();
  }

  int rowCount() {
    return rows.size();
  }

  double rowHeightPx(int index) {
    return rows.get(index).heightPx();
  }

  /** 見出しと全部の行の高さ（px）。 */
  double totalHeightPx() {
    double total = header.heightPx();
    for (FlowTableRow row : rows) {
      total += row.heightPx();
    }
    return total;
  }

  /**
   * 見出しと行 [from, to) を描く。
   *
   * @param path 表の場所（列のバーコードが描けないときに、その列の場所を知らせる）
   * @param leftMm 表の左端（mm）
   * @param topMm 見出しの上端（mm）
   */
  void draw(DrawContext page, String path, int from, int to, double leftMm, double topMm) {
    Canvas canvas = page.canvas();
    double y = topMm;
    double headerHeightMm = Units.pxToMm(header.heightPx());
    if (table.has("headerFill")) {
      canvas.fillRect(new Rect(leftMm, y, Units.pxToMm(grid.widthPx()), headerHeightMm), table.string("headerFill"));
    }
    drawCells(page, path, header, leftMm, y, Units.pxToMm(grid.headerBorderPx()), table.string("headerColor", Defaults.TEXT_COLOR));
    List<double[]> lines = new ArrayList<>();
    List<Double> tierLines = new ArrayList<>();
    if (!"none".equals(grid.borders())) {
      lines.add(new double[] {y, grid.borderPx()});
      lines.add(new double[] {y + headerHeightMm - Units.pxToMm(grid.borderPx()), grid.borderPx()});
    }
    addTierLine(tierLines, header, y);
    y += headerHeightMm;
    for (int index = from; index < to; index++) {
      FlowTableRow row = rows.get(index);
      double heightMm = Units.pxToMm(row.heightPx());
      fillRow(canvas, row, index, leftMm, y, heightMm);
      drawCells(page, path, row, leftMm, y, 0, null);
      double bottom = row.bottomBorderPx();
      if (bottom > 0) {
        lines.add(new double[] {y + heightMm - Units.pxToMm(bottom), bottom});
      }
      addTierLine(tierLines, row, y);
      y += heightMm;
    }
    grid.drawBorders(canvas, lines, leftMm, topMm, y);
    grid.drawTierLines(canvas, tierLines, leftMm);
  }

  private static void addTierLine(List<Double> tierLines, FlowTableRow row, double topMm) {
    if (row.tierLineTopPx() >= 0) {
      tierLines.add(topMm + Units.pxToMm(row.tierLineTopPx()));
    }
  }

  /** 行の背景：行の書式の fill、なければ列の backgroundColor、なければ偶数行の stripeFill。2段の明細では1件の全体に敷く。 */
  private void fillRow(Canvas canvas, FlowTableRow row, int index, double leftMm, double topMm, double heightMm) {
    String stripe = index % 2 == 1 ? table.string("stripeFill", null) : null;
    if (row.spanning()) {
      if (stripe != null) {
        canvas.fillRect(new Rect(leftMm, topMm, Units.pxToMm(grid.widthPx()), heightMm), stripe);
      }
      return;
    }
    String rowFill = row.style() == null ? null : row.style().string("fill", null);
    for (int column = 0; column < columns.size(); column++) {
      String fill = rowFill != null ? rowFill : columns.get(column).string("backgroundColor", stripe);
      if (fill != null) {
        double x = leftMm + Units.pxToMm(grid.columnXPx(column));
        double width = Units.pxToMm(grid.columnXPx(column + 1) - grid.columnXPx(column));
        canvas.fillRect(new Rect(x, topMm, width, heightMm), fill);
      }
    }
  }

  /**
   * 行のセルの中身を描く。
   *
   * @param borderTopMm 行の上端から、セルの余白が始まるまでの距離（見出しの上の罫線）
   * @param headerColor 見出しの文字の色（本文の行では null）
   */
  private void drawCells(
      DrawContext page, String path, FlowTableRow row, double leftMm, double topMm, double borderTopMm, String headerColor) {
    double contentTop = topMm + borderTopMm + Units.pxToMm(grid.paddingPx());
    double lowerContentTop = topMm + Units.pxToMm(row.lowerContentTopPx());
    for (Cell cell : row.cells()) {
      int index = cell.column();
      boolean linear = cell.barcodeSpec() != null && !Barcodes.isTwoDimensional(cell.barcodeSpec().string("symbology"));
      double insetPx = grid.paddingPx() + grid.verticalBorderInsetPx(index, true);
      if (linear) {
        insetPx += LineMetrics.mmToLayoutUnit(FlowTableGrid.LINEAR_BARCODE_EXTRA_MM);
      }
      double x = leftMm + Units.pxToMm(grid.columnXPx(index) + insetPx);
      double top = cell.tier() == Tier.LOWER ? lowerContentTop : contentTop;
      if (cell.text() != null) {
        TextPainter.paint(page, cell.text(), x, top, 0, textColor(row, index, headerColor));
      } else if (cell.barcodeSpec() != null) {
        double width = Units.pxToMm(grid.contentWidthPx(index, linear));
        Rect area = new Rect(x, top, width, Units.pxToMm(cell.contentHeightPx()));
        BarcodeDrawer.draw(cell.barcodeSpec(), cell.barcodeValue(), ComponentPaths.column(path, index), area, page);
      }
    }
  }

  /** セルの文字の色：見出しの色、行の書式の color、列の color の順に使う。 */
  private String textColor(FlowTableRow row, int columnIndex, String headerColor) {
    if (headerColor != null) {
      return headerColor;
    }
    if (row.spanning()) {
      return Defaults.TEXT_COLOR;
    }
    String columnColor = columns.get(columnIndex).string("color", Defaults.TEXT_COLOR);
    return row.style() == null ? columnColor : row.style().string("color", columnColor);
  }
}
