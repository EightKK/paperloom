package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.ComponentPaths;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.barcode.BarcodeDrawer;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.layout.FlowLayout;
import dev.paperloom.pdf.draw.table.FlowTableCells.Cell;
import dev.paperloom.pdf.draw.table.FlowTableCells.Tier;
import dev.paperloom.pdf.draw.table.RowPiece.PlacedCell;
import dev.paperloom.pdf.draw.text.TextPainter;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.trace.TraceEntry.HiddenReason;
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
 *   <li>行の途中では改ページしない。改ページしたら見出しの行を繰り返す。1ページより高い行だけは、文字の行の境で
 *       ページごとの部分に分け、続きを次のページの見出しの下に描く（{@link FlowTableRowSplit}）
 *   <li>2段の明細（下段 lower のある列がある表）では、見出しと1件の行を上段と下段に分ける（{@link FlowTableRows}）。
 *       1件の途中では改ページしない（1ページより高い1件を除く）
 * </ul>
 *
 * 長さはすべて px（LayoutUnit の 1/64 px に切り捨てた値）。
 */
public final class FlowTable {

  private final JsonObject table;
  private final List<JsonObject> columns;
  private final FlowTableGrid grid;
  private final FlowTableRow header;
  private final List<FlowTableRow> rows = new ArrayList<>();

  public FlowTable(JsonObject table, double widthPx, DrawContext context) {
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

  public double headerHeightPx() {
    return header.heightPx();
  }

  public int rowCount() {
    return rows.size();
  }

  public double rowHeightPx(int index) {
    return rows.get(index).heightPx();
  }

  /** 行の全部を1ページに描く部分。 */
  RowPiece piece(int index) {
    return RowPiece.whole(index, rows.get(index), grid.paddingPx());
  }

  /** すべての行を、分けずに描く部分。 */
  public List<RowPiece> wholeRows() {
    List<RowPiece> pieces = new ArrayList<>();
    for (int index = 0; index < rows.size(); index++) {
      pieces.add(piece(index));
    }
    return pieces;
  }

  /**
   * 1ページの描ける領域（pageHeightPx）より高い行を分けられるか。見出しだけでページが埋まるときは、続きを置く場所がない。
   */
  boolean canSplit(double pageHeightPx) {
    return pageHeightPx - header.heightPx() >= FlowLayout.MIN_PAGE_HEIGHT_PX;
  }

  /**
   * 1ページより高い行を、ページごとの部分に分ける（{@link FlowTableRowSplit}）。
   *
   * @param topPx 最初のページで行を置く位置（描ける領域の上端から）
   * @return ページごとの部分。2つ目からは、次のページの見出しの下に置く
   */
  List<RowPiece> split(int index, double topPx, double pageHeightPx) {
    return new FlowTableRowSplit(grid, header.heightPx(), pageHeightPx).split(index, rows.get(index), topPx);
  }

  /** 帳票定義の表。 */
  public JsonObject component() {
    return table;
  }

  /** 表の幅（px）。 */
  public double widthPx() {
    return grid.widthPx();
  }

  /** 見出しと全部の行の高さ（px）。 */
  public double totalHeightPx() {
    double total = header.heightPx();
    for (FlowTableRow row : rows) {
      total += row.heightPx();
    }
    return total;
  }

  /**
   * 見出しと、行（の部分）を上から順に描く。
   *
   * @param path 表の場所（列のバーコードが描けないときに、その列の場所を知らせる。続きのページに描くセルも同じ場所）
   * @param pieces 描く行の全部か一部（{@link #piece}・{@link #split}）
   * @param leftMm 表の左端（mm）
   * @param topMm 見出しの上端（mm）
   */
  public void draw(DrawContext page, String path, List<RowPiece> pieces, double leftMm, double topMm) {
    Canvas canvas = page.canvas();
    double y = topMm;
    double headerHeightMm = Units.pxToMm(header.heightPx());
    if (table.has("headerFill")) {
      canvas.fillRect(new Rect(leftMm, y, Units.pxToMm(grid.widthPx()), headerHeightMm), table.string("headerFill"));
    }
    RowPiece headerPiece = RowPiece.whole(-1, header, grid.headerBorderPx() + grid.paddingPx());
    drawCells(page, path, headerPiece, leftMm, y, table.string("headerColor", Defaults.TEXT_COLOR));
    // 見出しは続きのページで繰り返したものでも、その下の行は初めて描くもの（途中で分けた行はセルごとに決める）。
    page.trace().continued(false);
    List<double[]> lines = new ArrayList<>();
    List<Double> tierLines = new ArrayList<>();
    if (!"none".equals(grid.borders())) {
      lines.add(new double[] {y, grid.borderPx()});
      lines.add(new double[] {y + headerHeightMm - Units.pxToMm(grid.borderPx()), grid.borderPx()});
    }
    addTierLine(tierLines, headerPiece, y);
    y += headerHeightMm;
    for (RowPiece piece : pieces) {
      double heightMm = Units.pxToMm(piece.heightPx());
      fillRow(canvas, piece.row(), piece.index(), leftMm, y, heightMm);
      drawCells(page, path, piece, leftMm, y, null);
      double bottom = piece.bottomBorderPx();
      if (bottom > 0) {
        lines.add(new double[] {y + heightMm - Units.pxToMm(bottom), bottom});
      }
      addTierLine(tierLines, piece, y);
      y += heightMm;
    }
    // 行の途中で分けたページでは、Chrome と同じく、表の外枠の下の線を引かない。
    boolean closed = pieces.isEmpty() || pieces.get(pieces.size() - 1).complete();
    grid.drawBorders(canvas, lines, leftMm, topMm, y, closed);
    grid.drawTierLines(canvas, tierLines, leftMm);
  }

  private static void addTierLine(List<Double> tierLines, RowPiece piece, double topMm) {
    if (piece.tierLineTopPx() >= 0) {
      tierLines.add(topMm + Units.pxToMm(piece.tierLineTopPx()));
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
   * 行（の部分）のセルの中身を描く。
   *
   * @param topMm 行（の部分）の上端
   * @param headerColor 見出しの文字の色（本文の行では null）
   */
  private void drawCells(DrawContext page, String path, RowPiece piece, double leftMm, double topMm, String headerColor) {
    traceEmptyBarcodes(page, path, piece);
    for (PlacedCell placed : piece.cells()) {
      Cell cell = placed.cell();
      int index = cell.column();
      boolean linear = cell.barcodeSpec() != null && !Barcodes.isTwoDimensional(cell.barcodeSpec().string("symbology"));
      double insetPx = grid.paddingPx() + grid.verticalBorderInsetPx(index, true);
      if (linear) {
        insetPx += LineMetrics.mmToLayoutUnit(FlowTableGrid.LINEAR_BARCODE_EXTRA_MM);
      }
      double x = leftMm + Units.pxToMm(grid.columnXPx(index) + insetPx);
      double top = topMm + Units.pxToMm(placed.topPx());
      if (cell.text() != null) {
        // 空の表の文言は列をまたぐので、列ではなく表の場所で知らせる。
        String cellPath = piece.row().spanning() ? path : ComponentPaths.column(path, index);
        Rect area = new Rect(x, top, contentWidthMm(piece, index), Units.pxToMm(cell.contentHeightPx()));
        traceCell(page, path, piece, cell, area);
        page.trace().text(cell.content(), cell.text());
        TextPainter.paint(page, cellPath, cell.text(), x, top, 0, textColor(piece.row(), index, headerColor));
      } else if (cell.barcodeSpec() != null) {
        double width = Units.pxToMm(grid.contentWidthPx(index, linear));
        Rect area = new Rect(x, top, width, Units.pxToMm(cell.contentHeightPx()));
        traceCell(page, path, piece, cell, area);
        BarcodeDrawer.draw(cell.barcodeSpec(), cell.barcodeValue(), ComponentPaths.column(path, index), area, page);
      }
    }
  }

  /** セルの中身の幅（mm）。空の表の文言は、表の幅いっぱいの1つのセルに置く。 */
  private double contentWidthMm(RowPiece piece, int column) {
    boolean spanning = piece.row().spanning();
    return Units.pxToMm(spanning ? grid.widthPx() - grid.paddingPx() * 2 : grid.contentWidthPx(column, false));
  }

  /** セルを記録する。area はセルの中身の範囲。 */
  private void traceCell(DrawContext page, String path, RowPiece piece, Cell cell, Rect area) {
    if (piece.row().spanning()) {
      page.trace().part("emptyText", ComponentPaths.emptyText(path), table, area);
      return;
    }
    String cellPath = cellPath(path, cell);
    if (piece.index() < 0) {
      page.trace().part("headerCell", ComponentPaths.header(cellPath), table, area);
      return;
    }
    page.trace().continued(cell.continued());
    page.trace().cell(table, cellPath, piece.index(), rowData(page, piece), fieldOf(cell), area);
    page.trace().continued(false);
  }

  /** 値が空で描かないバーコードを記録する。行を分けたときは、最初の部分で1回だけ記録する。 */
  private void traceEmptyBarcodes(DrawContext page, String path, RowPiece piece) {
    if (piece.continued()) {
      return;
    }
    for (Cell cell : piece.row().cells()) {
      if (cell.text() == null && cell.barcodeSpec() == null) {
        page.trace()
            .hiddenCell(
                table, cellPath(path, cell), piece.index(), rowData(page, piece), fieldOf(cell), HiddenReason.EMPTY_VALUE);
      }
    }
  }

  private static String cellPath(String path, Cell cell) {
    String column = ComponentPaths.column(path, cell.column());
    return cell.tier() == Tier.LOWER ? ComponentPaths.lower(column) : column;
  }

  private String fieldOf(Cell cell) {
    JsonObject column = columns.get(cell.column());
    return (cell.tier() == Tier.LOWER ? column.object("lower") : column).string("field");
  }

  private Map<String, Object> rowData(DrawContext page, RowPiece piece) {
    return page.scope().lists().get(table.string("source")).get(piece.index());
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
