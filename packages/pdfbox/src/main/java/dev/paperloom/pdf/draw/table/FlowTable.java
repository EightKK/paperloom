package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.ComponentPaths;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.barcode.BarcodeDrawer;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.image.ImageDrawer;
import dev.paperloom.pdf.draw.layout.FlowLayout;
import dev.paperloom.pdf.draw.table.FlowTableCells.Cell;
import dev.paperloom.pdf.draw.table.FlowTableCells.Tier;
import dev.paperloom.pdf.draw.table.FlowTableHeader.TierLine;
import dev.paperloom.pdf.draw.table.FlowTableHeader.VerticalGap;
import dev.paperloom.pdf.draw.table.FlowTableRows.RowPosition;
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
 *   <li>まとめの見出し（headerGroups）は、列の見出しの上の段に描く（{@link FlowTableHeader}）
 *   <li>行の書式で横に結合したセル（mergedCells）は、範囲の列をまたぐ1つのセルにする（{@link MergedCells}）
 *   <li>グループ（group）のある表では、グループの最初の行の上に、表の幅いっぱいの見出しの行を入れる（{@link FlowTableGroups}）
 * </ul>
 *
 * 長さはすべて px（LayoutUnit の 1/64 px に切り捨てた値）。
 */
public final class FlowTable {

  /** 1ページに収まらない行の判定で、計測の丸めとして許す高さ（px。0.1mm。ブラウザの診断と同じ）。 */
  private static final double HEIGHT_TOLERANCE_PX = Units.mmToPx(0.1);

  private final JsonObject table;
  private final List<JsonObject> columns;
  private final FlowTableGrid grid;
  private final FlowTableHeader header;
  private final List<FlowTableRow> rows = new ArrayList<>();
  private final FlowTableGroups groups;
  /** 行ごとの、その行の入っているグループの見出し。見出しのない行では null。 */
  private final List<FlowTableRow> groupHeaders = new ArrayList<>();

  public FlowTable(JsonObject table, double widthPx, DrawContext context) {
    this.table = table;
    this.columns = table.objects("columns");
    this.grid = new FlowTableGrid(table, columns, widthPx);
    FlowTableCells cells = new FlowTableCells(table, columns, grid, context);
    FlowTableRows layout = new FlowTableRows(table, columns, grid, cells);
    this.header = FlowTableHeader.of(table, grid, cells);
    List<Map<String, Object>> data = context.scope().lists().getOrDefault(table.string("source"), List.of());
    this.groups = new FlowTableGroups(table, data);
    boolean hasGroups = table.has("group");
    for (int index = 0; index < data.size(); index++) {
      boolean continues = !groups.isFirst(index);
      RowPosition position = RowPosition.MIDDLE;
      if (index == 0 && !hasGroups) {
        position = RowPosition.BELOW_HEADER;
      } else if (hasGroups && !continues && !groups.hasHeader(index)) {
        position = RowPosition.TOP_OF_GROUP;
      }
      rows.add(layout.body(data.get(index), position, groups.isLast(index)));
      groupHeaders.add(
          !groups.hasHeader(index)
              ? null
              : continues ? groupHeaders.getLast() : layout.groupHeader(data.get(index)));
    }
    if (data.isEmpty() && table.has("emptyText")) {
      rows.add(layout.empty());
    }
  }

  public double headerHeightPx() {
    return header.heightPx();
  }

  /** 列の見出しと同じページに置く、最初の行の高さ（グループの見出しも含む）。行がなければ 0。 */
  public double firstRowHeightPx() {
    return rows.isEmpty() ? 0 : groupHeaderHeightPx(0) + rowHeightPx(0);
  }

  public int rowCount() {
    return rows.size();
  }

  public double rowHeightPx(int index) {
    return rows.get(index).heightPx();
  }

  /** 改ページの指定（group・rowBreaks）があり、行があるか。 */
  boolean isGrouping() {
    return !groupHeaders.isEmpty() && (table.has("group") || table.has("rowBreaks"));
  }

  FlowTableGroups groups() {
    return groups;
  }

  /** 行の入っているグループの見出しの高さ。見出しのない行では 0。 */
  double groupHeaderHeightPx(int index) {
    FlowTableRow row = index < groupHeaders.size() ? groupHeaders.get(index) : null;
    return row == null ? 0 : row.heightPx();
  }

  /** 行の入っているグループの見出し。continued は、前のページで描いた見出しをもう一度描くか。 */
  RowPiece groupHeaderPiece(int index, boolean continued) {
    RowPiece piece = RowPiece.whole(index, groupHeaders.get(index), grid);
    return continued ? piece.asContinued() : piece;
  }

  /** 改ページの指定がある表で、行（の最初の部分）が、見出しと合わせて1ページに収まらないか。 */
  public boolean isTooTall(RowPiece piece, double pageHeightPx) {
    int index = piece.index();
    return isGrouping()
        && !piece.isGroupHeader()
        && !piece.continued()
        && header.heightPx() + groupHeaderHeightPx(index) + rowHeightPx(index) > pageHeightPx + HEIGHT_TOLERANCE_PX;
  }

  /** 行の全部を1ページに描く部分。 */
  RowPiece piece(int index) {
    return RowPiece.whole(index, rows.get(index), grid);
  }

  /** すべての行を、分けずに描く部分。 */
  public List<RowPiece> wholeRows() {
    List<RowPiece> pieces = new ArrayList<>();
    for (int index = 0; index < rows.size(); index++) {
      if (index < groupHeaders.size() && groupHeaders.get(index) != null && groups.isFirst(index)) {
        pieces.add(groupHeaderPiece(index, false));
      }
      pieces.add(piece(index));
    }
    return pieces;
  }

  /**
   * 1ページの描ける領域（pageHeightPx）より高い行を分けられるか。見出しだけでページが埋まるときは、続きを置く場所がない。
   */
  boolean canSplit(int index, double pageHeightPx) {
    return pageHeightPx - header.heightPx() - groupHeaderHeightPx(index) >= FlowLayout.MIN_PAGE_HEIGHT_PX;
  }

  /**
   * 1ページより高い行を、ページごとの部分に分ける（{@link FlowTableRowSplit}）。
   *
   * @param topPx 最初のページで行を置く位置（描ける領域の上端から）
   * @return ページごとの部分。2つ目からは、次のページの見出しの下に置く
   */
  List<RowPiece> split(int index, double topPx, double pageHeightPx) {
    return new FlowTableRowSplit(grid, header.heightPx() + groupHeaderHeightPx(index), pageHeightPx).split(index, rows.get(index), topPx);
  }

  /** 帳票定義の表。 */
  public JsonObject component() {
    return table;
  }

  /** 表の幅（px）。 */
  public double widthPx() {
    return grid.widthPx();
  }

  /** 見出し（グループの見出しも）と全部の行の高さ（px）。 */
  public double totalHeightPx() {
    return header.heightPx() + wholeRows().stream().mapToDouble(RowPiece::heightPx).sum();
  }

  /**
   * 見出しと、行（の部分）を上から順に描く。
   *
   * @param path 表の場所（列のバーコードや画像が描けないときに、その列の場所を知らせる。続きのページに描くセルも同じ場所）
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
    drawCells(page, path, header.piece(), leftMm, y, table.string("headerColor", Defaults.TEXT_COLOR));
    // 見出しは続きのページで繰り返したものでも、その下の行は初めて描くもの（途中で分けた行はセルごとに決める）。
    page.trace().continued(false);
    List<double[]> lines = new ArrayList<>();
    List<TierLine> tierLines = new ArrayList<>(header.tierLines());
    List<VerticalGap> gaps = new ArrayList<>(header.gaps());
    double offsetPx = header.heightPx();
    if (!"none".equals(grid.borders())) {
      lines.add(new double[] {y, grid.borderPx()});
      lines.add(new double[] {y + headerHeightMm - Units.pxToMm(grid.borderPx()), grid.borderPx()});
    }
    y += headerHeightMm;
    for (RowPiece piece : pieces) {
      double heightMm = Units.pxToMm(piece.heightPx());
      fillRow(canvas, piece.row(), piece.index(), leftMm, y, heightMm);
      drawCells(page, path, piece, leftMm, y, null);
      double bottom = piece.bottomBorderPx();
      if (bottom > 0) {
        lines.add(new double[] {y + heightMm - Units.pxToMm(bottom), bottom});
      }
      for (TierLine line : piece.tierLines()) {
        tierLines.add(new TierLine(line.run(), offsetPx + line.topPx()));
      }
      for (VerticalGap gap : piece.gaps()) {
        gaps.add(new VerticalGap(gap.column(), gap.endColumn(), offsetPx + gap.topPx(), offsetPx + gap.bottomPx()));
      }
      offsetPx += piece.heightPx();
      y += heightMm;
    }
    // 行の途中で分けたページでは、Chrome と同じく、表の外枠の下の線を引かない。
    boolean closed = pieces.isEmpty() || pieces.get(pieces.size() - 1).complete();
    grid.drawBorders(canvas, lines, gaps, leftMm, topMm, y, closed);
    grid.drawTierLines(canvas, tierLines, leftMm, topMm);
  }

  /** 行の背景：行の書式の fill、なければ列の backgroundColor、なければ偶数行の stripeFill。2段の明細では1件の全体に、結合したセルでは最初の列の色を範囲の全体に敷く。 */
  private void fillRow(Canvas canvas, FlowTableRow row, int index, double leftMm, double topMm, double heightMm) {
    if (row.groupHeader() != null) {
      if (row.groupHeader().has("fill")) {
        canvas.fillRect(new Rect(leftMm, topMm, Units.pxToMm(grid.widthPx()), heightMm), row.groupHeader().string("fill"));
      }
      return;
    }
    String stripe = index % 2 == 1 ? table.string("stripeFill", null) : null;
    if (row.spanning()) {
      if (stripe != null) {
        canvas.fillRect(new Rect(leftMm, topMm, Units.pxToMm(grid.widthPx()), heightMm), stripe);
      }
      return;
    }
    String rowFill = row.style() == null ? null : row.style().string("fill", null);
    for (Cell cell : row.cells()) {
      int column = cell.column();
      String fill = rowFill != null ? rowFill : columns.get(column).string("backgroundColor", stripe);
      if (fill != null && cell.tier() != Tier.LOWER) {
        double x = leftMm + Units.pxToMm(grid.columnXPx(column));
        double width = Units.pxToMm(grid.columnXPx(cell.endColumn()) - grid.columnXPx(column));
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
    traceHiddenCells(page, path, piece);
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
        String cellPath = piece.row().spanning() ? spanningPath(path, piece) : textPath(path, cell);
        Rect area = new Rect(x, top, contentWidthMm(piece, cell), Units.pxToMm(cell.contentHeightPx()));
        traceCell(page, path, piece, cell, area);
        page.trace().text(cell.content(), cell.text());
        TextPainter.paint(page, cellPath, cell.text(), x, top, 0, textColor(piece.row(), index, headerColor));
      } else if (cell.barcodeSpec() != null) {
        double width = Units.pxToMm(grid.contentWidthPx(index, cell.endColumn(), linear));
        Rect area = new Rect(x, top, width, Units.pxToMm(cell.contentHeightPx()));
        traceCell(page, path, piece, cell, area);
        BarcodeDrawer.draw(cell.barcodeSpec(), cell.barcodeValue(), ComponentPaths.column(path, index), area, page);
      } else if (cell.imageSpec() != null) {
        double width = Units.pxToMm(grid.contentWidthPx(index, cell.endColumn(), false));
        Rect area = new Rect(x, top, width, Units.pxToMm(cell.contentHeightPx()));
        traceCell(page, path, piece, cell, area);
        ImageDrawer.drawSource(cell.imageSpec(), cell.imagePath(), ComponentPaths.column(path, index), area, page);
      }
    }
  }

  /** セルの中身の幅（mm）。空の表の文言は、表の幅いっぱいの1つのセルに置く。 */
  private double contentWidthMm(RowPiece piece, Cell cell) {
    if (piece.isGroupHeader()) {
      return Units.pxToMm(grid.spanningContentWidthPx());
    }
    boolean spanning = piece.row().spanning();
    return Units.pxToMm(spanning ? grid.widthPx() - grid.paddingPx() * 2 : grid.contentWidthPx(cell.column(), cell.endColumn(), false));
  }

  /** セルを記録する。area はセルの中身の範囲。 */
  private void traceCell(DrawContext page, String path, RowPiece piece, Cell cell, Rect area) {
    if (piece.isGroupHeader()) {
      page.trace().continued(piece.continued());
      String field = piece.row().groupHeader().string("field");
      int first = groups.firstOf(piece.index());
      page.trace().groupHeader(table, spanningPath(path, piece), first, rowData(page, first), field, area);
      page.trace().continued(false);
      return;
    }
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
    page.trace().cell(table, cellPath, piece.index(), rowData(page, piece.index()), cell.spec().string("field"), area);
    page.trace().continued(false);
  }

  /** 値が空で描かないバーコード・画像と、横に結合したセルの範囲に入る列を記録する。行を分けたときは、最初の部分で1回だけ記録する。 */
  private void traceHiddenCells(DrawContext page, String path, RowPiece piece) {
    if (piece.continued()) {
      return;
    }
    for (Cell cell : piece.row().cells()) {
      if (cell.text() == null && cell.barcodeSpec() == null && cell.imageSpec() == null) {
        traceHidden(page, cellPath(path, cell), piece, cell.spec(), HiddenReason.EMPTY_VALUE);
      }
    }
    if (piece.index() < 0 || piece.row().spanning()) {
      return;
    }
    MergedCells merged = MergedCells.of(table, rowData(page, piece.index()));
    for (int index = 0; index < columns.size(); index++) {
      if (merged.covers(index)) {
        JsonObject column = columns.get(index);
        String columnPath = ComponentPaths.column(path, index);
        traceHidden(page, columnPath, piece, column, HiddenReason.MERGED);
        if (column.has("lower")) {
          traceHidden(page, ComponentPaths.lower(columnPath), piece, column.object("lower"), HiddenReason.MERGED);
        }
      }
    }
  }

  private void traceHidden(DrawContext page, String cellPath, RowPiece piece, JsonObject spec, HiddenReason reason) {
    Map<String, Object> data = rowData(page, piece.index());
    page.trace().hiddenCell(table, cellPath, piece.index(), data, spec.string("field"), reason);
  }

  /** 列をまたぐ行の場所。グループの見出しは見出しの場所、空の表の文言は表の場所。 */
  private static String spanningPath(String path, RowPiece piece) {
    return piece.isGroupHeader() ? ComponentPaths.groupHeader(path) : path;
  }

  private static String cellPath(String path, Cell cell) {
    return path + cell.pointer();
  }

  /** 描けない文字を知らせる場所。下段の文字は列の場所で知らせる。 */
  private static String textPath(String path, Cell cell) {
    boolean isColumn = cell.pointer().startsWith("/columns/");
    return isColumn ? ComponentPaths.column(path, cell.column()) : cellPath(path, cell);
  }

  private Map<String, Object> rowData(DrawContext page, int index) {
    return page.scope().lists().get(table.string("source")).get(index);
  }

  /** セルの文字の色：見出しの色、行の書式の color、列の color の順に使う。 */
  private String textColor(FlowTableRow row, int columnIndex, String headerColor) {
    if (headerColor != null) {
      return headerColor;
    }
    if (row.groupHeader() != null) {
      return row.groupHeader().string("color", Defaults.TEXT_COLOR);
    }
    if (row.spanning()) {
      return Defaults.TEXT_COLOR;
    }
    String columnColor = columns.get(columnIndex).string("color", Defaults.TEXT_COLOR);
    return row.style() == null ? columnColor : row.style().string("color", columnColor);
  }
}
