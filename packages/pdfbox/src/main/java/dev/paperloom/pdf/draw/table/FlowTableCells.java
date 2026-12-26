package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.values.ComponentText;
import dev.paperloom.pdf.values.ValueResolver;
import java.util.List;
import java.util.Map;

/**
 * 流し込み型の表（{@link FlowTable}）のセルを作る。セルの文字は折り返して上に揃え、セルの高さはその中身の高さにする。
 * 長さは px（LayoutUnit の 1/64 px に切り捨てた値）。
 */
final class FlowTableCells {

  /** 表の文字の行の高さ（文字の大きさに対する比）。 */
  private static final double LINE_HEIGHT = 1.2;

  /** セルの段。BOTH は上下2段をつないだセルと、2段の明細でない表のセル。 */
  enum Tier { UPPER, LOWER, BOTH }

  /**
   * 1つのセル。text か barcode のどちらか（どちらもないこともある）。
   *
   * @param content 描く文字の全部。行の途中で分けたセルでも、分ける前の文字を持つ（描画の記録に使う）
   * @param continued 前のページで描き始めたセルの続きか
   */
  record Cell(
      int column,
      Tier tier,
      TextBlock text,
      JsonObject barcodeSpec,
      String barcodeValue,
      double contentHeightPx,
      String content,
      boolean continued) {

    private static Cell ofText(int column, Tier tier, TextBlock text, String content) {
      return new Cell(column, tier, text, null, null, text.heightPx(), content, false);
    }

    private static Cell ofBarcode(int column, Tier tier, JsonObject spec, String value, double heightPx) {
      return new Cell(column, tier, null, spec, value, heightPx, value, false);
    }

    /** 文字の行 [from, to) だけのセル。 */
    Cell slice(int from, int to) {
      TextBlock part = text.slice(from, to);
      return new Cell(column, tier, part, null, null, part.heightPx(), content, from > 0);
    }
  }

  private final JsonObject table;
  private final List<JsonObject> columns;
  private final FlowTableGrid grid;
  private final DrawContext context;

  FlowTableCells(JsonObject table, List<JsonObject> columns, FlowTableGrid grid, DrawContext context) {
    this.table = table;
    this.columns = columns;
    this.grid = grid;
    this.context = context;
  }

  /** 見出しの文字の形（太字。headerFontPt がなければ fontPt）。 */
  TextStyle headerStyle() {
    double fontPt = table.number("fontPt", Defaults.TABLE_FONT_PT);
    return new TextStyle(context.fontOf(table), true, table.number("headerFontPt", fontPt), LINE_HEIGHT, 0);
  }

  /** 行の文字の形。行の書式（rowStyles）の bold があれば太字。 */
  TextStyle bodyStyle(JsonObject rowStyle) {
    boolean bold = rowStyle != null && rowStyle.bool("bold", false);
    return new TextStyle(context.fontOf(table), bold, table.number("fontPt", Defaults.TABLE_FONT_PT), LINE_HEIGHT, 0);
  }

  /** 見出しのセル。cell は列そのもの（上段）か lower（下段）。 */
  Cell header(int index, Tier tier, JsonObject cell, TextStyle style) {
    String label = ValueResolver.resolveLabel(cell.string("header"), context.texts());
    TextBlock block = TextBlock.layout(label, style, context.fonts(), grid.contentWidthPx(index, false), true, cell.string("align", Defaults.HORIZONTAL_ALIGN));
    return Cell.ofText(index, tier, block, label);
  }

  /** 行の上段（列そのもの）のセル。バーコードの列は、値（format だけを当てたもの）が空ならバーコードを描かない。 */
  Cell upperBody(int index, Tier tier, Map<String, Object> data, TextStyle style) {
    JsonObject column = columns.get(index);
    if (column.has("barcode")) {
      JsonObject spec = column.object("barcode");
      String text = ComponentText.cellBarcodeValueOf(column, data, context.formats());
      double height = LineMetrics.mmToLayoutUnit(spec.number("heightMm", Defaults.TABLE_BARCODE_HEIGHT_MM));
      return text.isEmpty() ? Cell.ofBarcode(index, tier, null, null, 0) : Cell.ofBarcode(index, tier, spec, text, height);
    }
    return text(index, tier, column, data, style);
  }

  /** 文字のセル（上段か下段）。cell は列そのもの（上段）か lower（下段）。 */
  Cell text(int index, Tier tier, JsonObject cell, Map<String, Object> data, TextStyle style) {
    String text = ComponentText.cellTextOf(cell, data, context.formats());
    TextBlock block = TextBlock.layout(text, style, context.fonts(), grid.contentWidthPx(index, false), true, cell.string("align", Defaults.HORIZONTAL_ALIGN));
    return Cell.ofText(index, tier, block, text);
  }

  /** 一覧が空のときの文言（emptyText）を、表の幅いっぱいの1つのセルに置く。 */
  Cell empty() {
    return spanning(table.string("emptyText"), bodyStyle(null));
  }

  /** グループの見出しを、表の幅いっぱいの1つのセルに置く。 */
  Cell groupHeader(JsonObject header, Map<String, Object> data) {
    boolean bold = header.bool("bold", Defaults.TABLE_GROUP_HEADER_BOLD);
    double fontPt = table.number("fontPt", Defaults.TABLE_FONT_PT);
    TextStyle style = new TextStyle(context.fontOf(table), bold, fontPt, LINE_HEIGHT, 0);
    return spanning(ComponentText.cellTextOf(header, data, context.formats()), style);
  }

  private Cell spanning(String text, TextStyle style) {
    TextBlock block = TextBlock.layout(text, style, context.fonts(), grid.spanningContentWidthPx(), true, "left");
    return Cell.ofText(0, Tier.BOTH, block, text);
  }
}
