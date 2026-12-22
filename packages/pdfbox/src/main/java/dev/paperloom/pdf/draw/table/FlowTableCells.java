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

  /** 1つのセル。text か barcode のどちらか（どちらもないこともある）。 */
  record Cell(int column, Tier tier, TextBlock text, JsonObject barcodeSpec, String barcodeValue, double contentHeightPx) {}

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
    return new Cell(index, tier, block, null, null, block.heightPx());
  }

  /** 行の上段（列そのもの）のセル。バーコードの列は、値（format だけを当てたもの）が空ならバーコードを描かない。 */
  Cell upperBody(int index, Tier tier, Map<String, Object> data, TextStyle style) {
    JsonObject column = columns.get(index);
    if (column.has("barcode")) {
      JsonObject spec = column.object("barcode");
      String text = ComponentText.cellBarcodeValueOf(column, data, context.formats());
      double height = LineMetrics.mmToLayoutUnit(spec.number("heightMm", Defaults.TABLE_BARCODE_HEIGHT_MM));
      return text.isEmpty() ? new Cell(index, tier, null, null, null, 0) : new Cell(index, tier, null, spec, text, height);
    }
    return text(index, tier, column, data, style);
  }

  /** 文字のセル（上段か下段）。cell は列そのもの（上段）か lower（下段）。 */
  Cell text(int index, Tier tier, JsonObject cell, Map<String, Object> data, TextStyle style) {
    String text = ComponentText.cellTextOf(cell, data, context.formats());
    TextBlock block = TextBlock.layout(text, style, context.fonts(), grid.contentWidthPx(index, false), true, cell.string("align", Defaults.HORIZONTAL_ALIGN));
    return new Cell(index, tier, block, null, null, block.heightPx());
  }

  /** 一覧が空のときの文言（emptyText）を、表の幅いっぱいの1つのセルに置く。 */
  Cell empty() {
    double width =
        grid.widthPx()
            - grid.paddingPx() * 2
            - grid.verticalBorderInsetPx(0, true)
            - grid.verticalBorderInsetPx(columns.size() - 1, false);
    TextBlock block = TextBlock.layout(table.string("emptyText"), bodyStyle(null), context.fonts(), width, true, "left");
    return new Cell(0, Tier.BOTH, block, null, null, block.heightPx());
  }
}
