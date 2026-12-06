package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.values.RowStyles;
import dev.paperloom.pdf.values.ValueFormatter;
import dev.paperloom.pdf.values.ValueResolver;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 流し込み型の表（table）の並べ方と描き方。HTML の表（border-collapse）と同じ規則で大きさを決める。
 *
 * <ul>
 *   <li>列の幅は weight の比で表の幅を分ける
 *   <li>セルは上下左右に cellPaddingMm の余白を取り、文字は折り返して上に揃える
 *   <li>罫線の太さは px（1/96 インチ）の整数に丸める（1px 未満は 1px。Chrome の印刷と同じ）
 *   <li>行の途中では改ページしない。改ページしたら見出しの行を繰り返す
 *   <li>2段の明細（下段 lower のある列がある表）では、見出しと1件の行を上段と下段に分け、下段のない列は上下2段を
 *       つなぐ（HTML の rowspan="2"）。上段と下段の高さは {@link TierHeights} で決め、1件の途中では改ページしない
 * </ul>
 *
 * 長さはすべて px（LayoutUnit の 1/64 px に切り捨てた値）。行の位置は、Chrome の行の上端から、行の上の罫線のうち
 * 行に入る分（罫線の半分）だけ下にずらして持つ（見出しの高さに表の上の罫線を含めるため）。
 */
final class FlowTable {

  /** 表の文字の行の高さ（文字の大きさに対する比）。 */
  private static final double LINE_HEIGHT = 1.2;
  /** 1次元バーコードの列で、左右に足す余白（mm）。 */
  private static final double LINEAR_BARCODE_EXTRA_MM = 1;

  /** セルの段。BOTH は上下2段をつないだセルと、2段の明細でない表のセル。 */
  private enum Tier { UPPER, LOWER, BOTH }

  /** 1つのセル。text か barcode のどちらか（どちらもないこともある）。 */
  private record Cell(int column, Tier tier, TextBlock text, JsonObject barcodeSpec, String barcodeValue, double contentHeightPx) {}

  /**
   * 1行（2段の明細では上段と下段を合わせた1件）。cells は列の順（空の表の文言の行は1セル）。style は行の書式
   * （rowStyles）で、なければ null。lowerContentTopPx は行の上端から下段の文字の上端まで、tierLineTopPx は行の上端から
   * 段の間の罫線の上端まで（線がなければ負）。
   */
  private record Row(
      List<Cell> cells,
      double heightPx,
      boolean spanning,
      double bottomBorderPx,
      JsonObject style,
      double lowerContentTopPx,
      double tierLineTopPx) {

    static Row single(List<Cell> cells, double heightPx, boolean spanning, double bottomBorderPx, JsonObject style) {
      return new Row(cells, heightPx, spanning, bottomBorderPx, style, 0, -1);
    }
  }

  private final JsonObject table;
  private final DrawContext context;
  private final List<JsonObject> columns;
  private final boolean twoTier;
  private final double widthPx;
  private final double[] columnXs;
  private final double paddingPx;
  private final double borderPx;
  private final String borders;
  private final Row header;
  private final List<Row> rows = new ArrayList<>();

  FlowTable(JsonObject table, double widthPx, DrawContext context) {
    this.table = table;
    this.context = context;
    this.columns = table.objects("columns");
    this.twoTier = columns.stream().anyMatch(column -> column.has("lower"));
    this.widthPx = widthPx;
    this.borders = table.string("borders", Defaults.TABLE_BORDERS);
    this.paddingPx = LineMetrics.toLayoutUnit(Units.mmToPx(table.number("cellPaddingMm", Defaults.TABLE_CELL_PADDING_MM)));
    this.borderPx = "none".equals(borders) ? 0 : snapBorder(Units.mmToPx(table.number("lineMm", Defaults.LINE_MM)));
    this.columnXs = columnPositions();
    this.header = twoTier ? twoTierHeaderRow() : headerRow();
    List<Map<String, Object>> data = context.scope().lists().getOrDefault(table.string("source"), List.of());
    for (int index = 0; index < data.size(); index++) {
      boolean last = index == data.size() - 1;
      rows.add(twoTier ? twoTierBodyRow(data.get(index), index == 0, last) : bodyRow(data.get(index), last));
    }
    if (data.isEmpty() && table.has("emptyText")) {
      rows.add(emptyRow());
    }
  }

  /** 罫線の太さを px の整数にする。1px 未満は 1px、それ以上は切り捨て。 */
  private static double snapBorder(double px) {
    return px < 1 ? 1 : Math.floor(px);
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
    for (Row row : rows) {
      total += row.heightPx();
    }
    return total;
  }

  // ---- 並べ方 ----

  /**
   * 列の境目の位置（px）。左右の外側に縦の罫線があるとき（all・outer）は、外側の罫線の半分が表の幅に
   * 含まれるので、列はその内側（左右に罫線の半分ずつ狭めた幅）を分ける（border-collapse の規則）。
   */
  private double[] columnPositions() {
    double total = 0;
    for (JsonObject column : columns) {
      total += column.number("weight");
    }
    double edge = "all".equals(borders) || "outer".equals(borders) ? borderPx / 2 : 0;
    double inner = widthPx - edge * 2;
    double[] xs = new double[columns.size() + 1];
    xs[0] = edge;
    double sum = 0;
    for (int index = 0; index < columns.size(); index++) {
      sum += columns.get(index).number("weight");
      xs[index + 1] = edge + LineMetrics.toLayoutUnit(inner * sum / total);
    }
    return xs;
  }

  /** 列の中で文字を置ける幅（px）。罫線の半分と左右の余白を除く。 */
  private double contentWidthPx(int columnIndex, boolean linearBarcode) {
    double width = columnXs[columnIndex + 1] - columnXs[columnIndex];
    double inset = paddingPx * 2 + verticalBorderInsetPx(columnIndex, true) + verticalBorderInsetPx(columnIndex, false);
    if (linearBarcode) {
      inset += LineMetrics.toLayoutUnit(Units.mmToPx(LINEAR_BARCODE_EXTRA_MM)) * 2;
    }
    return Math.max(width - inset, 0);
  }

  /** セルの左（left）か右の縦の罫線のうち、セルの中に入る幅（罫線の半分）。 */
  private double verticalBorderInsetPx(int columnIndex, boolean left) {
    boolean edge = left ? columnIndex == 0 : columnIndex == columns.size() - 1;
    if ("all".equals(borders) || ("outer".equals(borders) && edge)) {
      return borderPx / 2;
    }
    return 0;
  }

  private TextStyle headerStyle() {
    double fontPt = table.number("fontPt", Defaults.TABLE_FONT_PT);
    return new TextStyle(context.fontOf(table), true, table.number("headerFontPt", fontPt), LINE_HEIGHT, 0);
  }

  private Cell headerCell(int index, Tier tier, JsonObject cell, TextStyle style) {
    String label = ValueResolver.resolveLabel(cell.string("header"), context.texts());
    TextBlock block = TextBlock.layout(label, style, context.fonts(), contentWidthPx(index, false), true, cell.string("align", Defaults.HORIZONTAL_ALIGN));
    return new Cell(index, tier, block, null, null, block.heightPx());
  }

  private Row headerRow() {
    TextStyle style = headerStyle();
    List<Cell> cells = new ArrayList<>();
    double content = 0;
    for (int index = 0; index < columns.size(); index++) {
      Cell cell = headerCell(index, Tier.BOTH, columns.get(index), style);
      cells.add(cell);
      content = Math.max(content, cell.contentHeightPx());
    }
    double top = "none".equals(borders) ? 0 : borderPx;
    double bottom = "none".equals(borders) ? 0 : borderPx;
    return Row.single(cells, top + paddingPx * 2 + content + bottom, false, bottom, null);
  }

  private Row bodyRow(Map<String, Object> data, boolean last) {
    JsonObject rowStyle = RowStyles.find(table, data);
    TextStyle style = bodyStyle(rowStyle);
    List<Cell> cells = new ArrayList<>();
    double content = 0;
    for (int index = 0; index < columns.size(); index++) {
      Cell cell = upperBodyCell(index, Tier.BOTH, data, style);
      cells.add(cell);
      content = Math.max(content, cell.contentHeightPx());
    }
    return Row.single(cells, paddingPx * 2 + content + rowBottomBorderPx(last), false, rowBottomBorderPx(last), rowStyle);
  }

  private TextStyle bodyStyle(JsonObject rowStyle) {
    boolean bold = rowStyle != null && rowStyle.bool("bold", false);
    return new TextStyle(context.fontOf(table), bold, table.number("fontPt", Defaults.TABLE_FONT_PT), LINE_HEIGHT, 0);
  }

  /** 行の上段（列そのもの）のセル。バーコードの列は、値（format だけを当てたもの）が空ならバーコードを描かない。 */
  private Cell upperBodyCell(int index, Tier tier, Map<String, Object> data, TextStyle style) {
    JsonObject column = columns.get(index);
    Object value = ValueResolver.rowValue(data, column.string("field"));
    if (column.has("barcode")) {
      JsonObject spec = column.object("barcode");
      String text = ValueFormatter.formatOnly(value, column.raw("format"), context.formats());
      double height = LineMetrics.toLayoutUnit(Units.mmToPx(spec.number("heightMm", Defaults.TABLE_BARCODE_HEIGHT_MM)));
      return text.isEmpty() ? new Cell(index, tier, null, null, null, 0) : new Cell(index, tier, null, spec, text, height);
    }
    return textCell(index, tier, column, data, style);
  }

  /** 文字のセル（上段か下段）。cell は列そのもの（上段）か lower（下段）。 */
  private Cell textCell(int index, Tier tier, JsonObject cell, Map<String, Object> data, TextStyle style) {
    String text = ValueFormatter.format(ValueResolver.rowValue(data, cell.string("field")), cell, context.formats());
    TextBlock block = TextBlock.layout(text, style, context.fonts(), contentWidthPx(index, false), true, cell.string("align", Defaults.HORIZONTAL_ALIGN));
    return new Cell(index, tier, block, null, null, block.heightPx());
  }

  private Row emptyRow() {
    double fontPt = table.number("fontPt", Defaults.TABLE_FONT_PT);
    TextStyle style = new TextStyle(context.fontOf(table), false, fontPt, LINE_HEIGHT, 0);
    double width = widthPx - paddingPx * 2 - verticalBorderInsetPx(0, true) - verticalBorderInsetPx(columns.size() - 1, false);
    TextBlock block = TextBlock.layout(table.string("emptyText"), style, context.fonts(), width, true, "left");
    return Row.single(
        List.of(new Cell(0, Tier.BOTH, block, null, null, block.heightPx())),
        paddingPx * 2 + block.heightPx() + rowBottomBorderPx(true),
        true,
        rowBottomBorderPx(true),
        null);
  }

  /** 行の下の罫線の太さ。outer では最後の行だけが表の外枠を持つ。 */
  private double rowBottomBorderPx(boolean last) {
    return switch (borders) {
      case "all", "horizontal" -> borderPx;
      case "outer" -> last ? borderPx : 0;
      default -> 0;
    };
  }

  // ---- 2段の明細の並べ方 ----

  /** 上段と下段の間の罫線のうち、片方の段に入る分（罫線の半分）。線を引くのは all と horizontal だけ。 */
  private double tierBorderHalfPx() {
    return "all".equals(borders) || "horizontal".equals(borders) ? borderPx / 2 : 0;
  }

  /** 列の順に、上段か上下2段をつないだセルを並べた後に、下段のセルを並べる。 */
  private List<Cell> twoTierHeaderCells() {
    TextStyle style = headerStyle();
    List<Cell> cells = new ArrayList<>();
    for (int index = 0; index < columns.size(); index++) {
      JsonObject column = columns.get(index);
      cells.add(headerCell(index, column.has("lower") ? Tier.UPPER : Tier.BOTH, column, style));
    }
    for (int index = 0; index < columns.size(); index++) {
      if (columns.get(index).has("lower")) {
        cells.add(headerCell(index, Tier.LOWER, columns.get(index).object("lower"), style));
      }
    }
    return cells;
  }

  /**
   * 2段の見出し。見出しの上下の罫線（none のほかは、表の外枠か見出しの下の線）は、半分がセルに入る。見出しの高さには、
   * Java の行の位置の持ち方に合わせて、表の上の罫線の外側の半分と、最初の行に入る見出しの下の罫線の半分も含める。
   */
  private Row twoTierHeaderRow() {
    List<Cell> cells = twoTierHeaderCells();
    double edge = "none".equals(borders) ? 0 : borderPx / 2;
    TierLayout layout = tierLayout(cells, edge, edge);
    double height = edge + layout.heights().upperPx() + layout.heights().lowerPx() + edge;
    return new Row(
        cells,
        height,
        false,
        "none".equals(borders) ? 0 : borderPx,
        null,
        edge + layout.lowerContentTopPx(),
        layout.tierLineTopPx() < 0 ? -1 : edge + layout.tierLineTopPx());
  }

  /** 2段の明細の1件。上の罫線の半分（top）は、Java の行の位置では前の行（見出し）に含めているので、行の高さから除く。 */
  private Row twoTierBodyRow(Map<String, Object> data, boolean first, boolean last) {
    JsonObject rowStyle = RowStyles.find(table, data);
    TextStyle style = bodyStyle(rowStyle);
    List<Cell> cells = new ArrayList<>();
    for (int index = 0; index < columns.size(); index++) {
      cells.add(upperBodyCell(index, columns.get(index).has("lower") ? Tier.UPPER : Tier.BOTH, data, style));
    }
    for (int index = 0; index < columns.size(); index++) {
      if (columns.get(index).has("lower")) {
        cells.add(textCell(index, Tier.LOWER, columns.get(index).object("lower"), data, style));
      }
    }
    double half = borderPx / 2;
    double top = switch (borders) {
      case "all", "horizontal" -> half;
      case "outer" -> first ? half : 0;
      default -> 0;
    };
    double bottom = switch (borders) {
      case "all", "horizontal" -> half;
      case "outer" -> last ? half : 0;
      default -> 0;
    };
    TierLayout layout = tierLayout(cells, top, bottom);
    double height = layout.heights().upperPx() + layout.heights().lowerPx() - top - bottom + rowBottomBorderPx(last);
    return new Row(
        cells,
        height,
        false,
        rowBottomBorderPx(last),
        rowStyle,
        layout.lowerContentTopPx() - top,
        layout.tierLineTopPx() < 0 ? -1 : layout.tierLineTopPx() - top);
  }

  /**
   * 上段と下段の高さ（Chrome の行の高さ）と、上段の上端からの下段の文字・段の間の罫線の位置。
   *
   * @param heights 上段と下段の行の高さ
   * @param lowerContentTopPx 上段の行の上端から、下段の文字の上端まで
   * @param tierLineTopPx 上段の行の上端から、段の間の罫線の上端まで（線を引かないときは負）
   */
  private record TierLayout(TierHeights heights, double lowerContentTopPx, double tierLineTopPx) {}

  /**
   * @param top 上段の行の上の罫線のうち、行に入る分
   * @param bottom 下段の行の下の罫線のうち、行に入る分
   */
  private TierLayout tierLayout(List<Cell> cells, double top, double bottom) {
    double upper = 0;
    double lower = 0;
    double spanning = -1;
    for (Cell cell : cells) {
      switch (cell.tier()) {
        case UPPER -> upper = Math.max(upper, cell.contentHeightPx());
        case LOWER -> lower = Math.max(lower, cell.contentHeightPx());
        case BOTH -> spanning = Math.max(spanning, cell.contentHeightPx());
      }
    }
    double tier = tierBorderHalfPx();
    TierHeights heights =
        TierHeights.distribute(
            top + paddingPx * 2 + upper + tier,
            tier + paddingPx * 2 + lower + bottom,
            spanning < 0 ? 0 : top + paddingPx * 2 + spanning + bottom);
    return new TierLayout(
        heights, heights.upperPx() + tier + paddingPx, tier > 0 ? heights.upperPx() - tier : -1);
  }

  // ---- 描き方 ----

  /**
   * 見出しと行 [from, to) を描く。
   *
   * @param leftMm 表の左端（mm）
   * @param topMm 見出しの上端（mm）
   */
  void draw(DrawContext page, int from, int to, double leftMm, double topMm) {
    Canvas canvas = page.canvas();
    double y = topMm;
    double headerHeightMm = Units.pxToMm(header.heightPx());
    if (table.has("headerFill")) {
      canvas.fillRect(new Rect(leftMm, y, Units.pxToMm(widthPx), headerHeightMm), table.string("headerFill"));
    }
    drawCells(page, header, leftMm, y, Units.pxToMm(borderTopPx()), table.string("headerColor", Defaults.TEXT_COLOR));
    List<double[]> lines = new ArrayList<>();
    List<Double> tierLines = new ArrayList<>();
    if (!"none".equals(borders)) {
      lines.add(new double[] {y, borderPx});
      lines.add(new double[] {y + headerHeightMm - Units.pxToMm(borderPx), borderPx});
    }
    addTierLine(tierLines, header, y);
    y += headerHeightMm;
    for (int index = from; index < to; index++) {
      Row row = rows.get(index);
      double heightMm = Units.pxToMm(row.heightPx());
      fillRow(canvas, row, index, leftMm, y, heightMm);
      drawCells(page, row, leftMm, y, 0, null);
      double bottom = row.bottomBorderPx();
      if (bottom > 0) {
        lines.add(new double[] {y + heightMm - Units.pxToMm(bottom), bottom});
      }
      addTierLine(tierLines, row, y);
      y += heightMm;
    }
    drawBorders(canvas, lines, leftMm, topMm, y);
    drawTierLines(canvas, tierLines, leftMm);
  }

  private double borderTopPx() {
    return "none".equals(borders) ? 0 : borderPx;
  }

  private static void addTierLine(List<Double> tierLines, Row row, double topMm) {
    if (row.tierLineTopPx() >= 0) {
      tierLines.add(topMm + Units.pxToMm(row.tierLineTopPx()));
    }
  }

  /** 行の背景：行の書式の fill、なければ列の backgroundColor、なければ偶数行の stripeFill。2段の明細では1件の全体に敷く。 */
  private void fillRow(Canvas canvas, Row row, int index, double leftMm, double topMm, double heightMm) {
    String stripe = index % 2 == 1 ? table.string("stripeFill", null) : null;
    if (row.spanning()) {
      if (stripe != null) {
        canvas.fillRect(new Rect(leftMm, topMm, Units.pxToMm(widthPx), heightMm), stripe);
      }
      return;
    }
    String rowFill = row.style() == null ? null : row.style().string("fill", null);
    for (int column = 0; column < columns.size(); column++) {
      String fill = rowFill != null ? rowFill : columns.get(column).string("backgroundColor", stripe);
      if (fill != null) {
        double x = leftMm + Units.pxToMm(columnXs[column]);
        double width = Units.pxToMm(columnXs[column + 1] - columnXs[column]);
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
      DrawContext page, Row row, double leftMm, double topMm, double borderTopMm, String headerColor) {
    double contentTop = topMm + borderTopMm + Units.pxToMm(paddingPx);
    double lowerContentTop = topMm + Units.pxToMm(row.lowerContentTopPx());
    for (Cell cell : row.cells()) {
      int index = cell.column();
      boolean linear = cell.barcodeSpec() != null && !Barcodes.isTwoDimensional(cell.barcodeSpec().string("symbology"));
      double insetPx = paddingPx + verticalBorderInsetPx(index, true);
      if (linear) {
        insetPx += LineMetrics.toLayoutUnit(Units.mmToPx(LINEAR_BARCODE_EXTRA_MM));
      }
      double x = leftMm + Units.pxToMm(columnXs[index] + insetPx);
      double top = cell.tier() == Tier.LOWER ? lowerContentTop : contentTop;
      if (cell.text() != null) {
        TextPainter.paint(page, cell.text(), x, top, 0, textColor(row, index, headerColor));
      } else if (cell.barcodeSpec() != null) {
        double width = Units.pxToMm(contentWidthPx(index, linear));
        Rect area = new Rect(x, top, width, Units.pxToMm(cell.contentHeightPx()));
        BarcodeDrawer.draw(cell.barcodeSpec(), cell.barcodeValue(), area, page);
      }
    }
  }

  /** セルの文字の色：見出しの色、行の書式の color、列の color の順に使う。 */
  private String textColor(Row row, int columnIndex, String headerColor) {
    if (headerColor != null) {
      return headerColor;
    }
    if (row.spanning()) {
      return Defaults.TEXT_COLOR;
    }
    String columnColor = columns.get(columnIndex).string("color", Defaults.TEXT_COLOR);
    return row.style() == null ? columnColor : row.style().string("color", columnColor);
  }

  /** 横の罫線（上端と太さ）と、all なら縦の罫線を描く。 */
  private void drawBorders(Canvas canvas, List<double[]> lines, double leftMm, double topMm, double bottomMm) {
    if ("none".equals(borders)) {
      return;
    }
    String color = table.string("lineColor", Defaults.TABLE_LINE_COLOR);
    double widthMm = Units.pxToMm(widthPx);
    if ("outer".equals(borders)) {
      // 外枠と見出しの下の線だけ。
      double border = Units.pxToMm(borderPx);
      canvas.fillRect(new Rect(leftMm, topMm, widthMm, border), color);
      canvas.fillRect(new Rect(leftMm, bottomMm - border, widthMm, border), color);
      canvas.fillRect(new Rect(leftMm - border / 2, topMm, border, bottomMm - topMm), color);
      canvas.fillRect(new Rect(leftMm + widthMm - border / 2, topMm, border, bottomMm - topMm), color);
      double[] headerLine = lines.get(1);
      canvas.fillRect(new Rect(leftMm, headerLine[0], widthMm, Units.pxToMm(headerLine[1])), color);
      return;
    }
    for (double[] line : lines) {
      canvas.fillRect(new Rect(leftMm, line[0], widthMm, Units.pxToMm(line[1])), color);
    }
    if ("all".equals(borders)) {
      double border = Units.pxToMm(borderPx);
      for (double x : columnXs) {
        canvas.fillRect(new Rect(leftMm + Units.pxToMm(x) - border / 2, topMm, border, bottomMm - topMm), color);
      }
    }
  }

  /**
   * 上段と下段の間の罫線。下段のある列が続く範囲ごとに引く。縦の罫線がある（all）ときは、その半分まで延ばして継ぎ目を埋める。
   *
   * @param tierLines 線の上端（mm）
   */
  private void drawTierLines(Canvas canvas, List<Double> tierLines, double leftMm) {
    if (tierLines.isEmpty()) {
      return;
    }
    String color = table.string("lineColor", Defaults.TABLE_LINE_COLOR);
    double border = Units.pxToMm(borderPx);
    double extend = "all".equals(borders) ? border / 2 : 0;
    for (int start = 0; start < columns.size(); start++) {
      if (!columns.get(start).has("lower")) {
        continue;
      }
      int end = start;
      while (end + 1 < columns.size() && columns.get(end + 1).has("lower")) {
        end++;
      }
      double from = leftMm + Units.pxToMm(columnXs[start]) - extend;
      double width = Units.pxToMm(columnXs[end + 1] - columnXs[start]) + extend * 2;
      for (double top : tierLines) {
        canvas.fillRect(new Rect(from, top, width, border), color);
      }
      start = end;
    }
  }
}
