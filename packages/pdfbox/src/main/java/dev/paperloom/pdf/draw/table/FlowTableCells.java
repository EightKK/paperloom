package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.table.HeaderCells.HeaderCell;
import dev.paperloom.pdf.draw.table.MergedCells.MergedCell;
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
   * 1つのセル。文字（text）・バーコード（barcodeSpec）・画像（imageSpec）のどれか1つを持つ（値が空のバーコードと画像では、どれも null）。
   *
   * @param column 最初の列
   * @param endColumn 最後の列の次。結合したセルとまとめの見出しは、列をまたぐ
   * @param spec セルの指定（列・下段・まとめの見出し・結合したセル）。表の幅いっぱいのセルでは null
   * @param pointer 表から spec の場所への JSON Pointer の続き。表の幅いっぱいのセルでは空
   * @param content 描く文字の全部。行の途中で分けたセルでも、分ける前の文字を持つ（描画の記録に使う）
   * @param continued 前のページで描き始めたセルの続きか
   */
  record Cell(
      int column,
      int endColumn,
      Tier tier,
      JsonObject spec,
      String pointer,
      TextBlock text,
      JsonObject barcodeSpec,
      String barcodeValue,
      JsonObject imageSpec,
      String imagePath,
      double contentHeightPx,
      String content,
      boolean continued) {

    private static Cell ofBarcode(int column, Tier tier, JsonObject spec, JsonObject barcode, String value, double heightPx) {
      return new Cell(
          column, column + 1, tier, spec, columnPointer(column, tier), null, barcode, value, null, null, heightPx, value, false);
    }

    private static Cell ofImage(int column, Tier tier, JsonObject spec, JsonObject image, String src, double heightPx) {
      return new Cell(
          column, column + 1, tier, spec, columnPointer(column, tier), null, null, null, image, src, heightPx, src, false);
    }

    /** 文字の行 [from, to) だけのセル。 */
    Cell slice(int from, int to) {
      TextBlock part = text.slice(from, to);
      return new Cell(
          column, endColumn, tier, spec, pointer, part, null, null, null, null, part.heightPx(), content, from > 0);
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

  /** 見出しのセル。 */
  Cell header(HeaderCell header, TextStyle style) {
    String label = ValueResolver.resolveLabel(header.spec().string("header"), context.texts());
    String align = header.align(table);
    return textCell(header.column(), header.endColumn(), Tier.BOTH, header.spec(), header.pointer(), label, align, style);
  }

  /** 横に結合したセル。2段の明細では、上下2段をつなぐ。 */
  Cell merged(MergedCell merged, Map<String, Object> data, TextStyle style) {
    JsonObject spec = merged.spec();
    String text = ComponentText.cellTextOf(spec, data, context.formats());
    String align = spec.string("align", Defaults.HORIZONTAL_ALIGN);
    return textCell(merged.column(), merged.endColumn(), Tier.BOTH, spec, merged.pointer(), text, align, style);
  }

  /** 行の上段（列そのもの）のセル。バーコードの列は値（format だけを当てたもの）が、画像の列は値（画像のパス）が空なら、何も描かず高さも取らない。 */
  Cell upperBody(int index, Tier tier, Map<String, Object> data, TextStyle style) {
    JsonObject column = columns.get(index);
    if (column.has("barcode")) {
      JsonObject spec = column.object("barcode");
      String text = ComponentText.cellBarcodeValueOf(column, data, context.formats());
      double height = LineMetrics.mmToLayoutUnit(spec.number("heightMm", Defaults.TABLE_BARCODE_HEIGHT_MM));
      return text.isEmpty()
          ? Cell.ofBarcode(index, tier, column, null, null, 0)
          : Cell.ofBarcode(index, tier, column, spec, text, height);
    }
    if (column.has("image")) {
      JsonObject spec = column.object("image");
      // 書式は使わない。文字でない値は、image 部品の field と同じく空とみなす。
      Object value = ValueResolver.rowValue(data, column.string("field"));
      String src = value instanceof String path ? path : "";
      double height = LineMetrics.mmToLayoutUnit(spec.number("heightMm", Defaults.TABLE_IMAGE_HEIGHT_MM));
      return src.isEmpty()
          ? Cell.ofImage(index, tier, column, null, null, 0)
          : Cell.ofImage(index, tier, column, spec, src, height);
    }
    return text(index, tier, column, data, style);
  }

  /** 文字のセル（上段か下段）。cell は列そのもの（上段）か lower（下段）。 */
  Cell text(int index, Tier tier, JsonObject cell, Map<String, Object> data, TextStyle style) {
    String text = ComponentText.cellTextOf(cell, data, context.formats());
    String align = cell.string("align", Defaults.HORIZONTAL_ALIGN);
    return textCell(index, index + 1, tier, cell, columnPointer(index, tier), text, align, style);
  }

  private Cell textCell(
      int column, int endColumn, Tier tier, JsonObject spec, String pointer, String text, String align, TextStyle style) {
    double width = grid.contentWidthPx(column, endColumn, false);
    TextBlock block = TextBlock.layout(text, style, context.fonts(), width, true, align);
    return new Cell(column, endColumn, tier, spec, pointer, block, null, null, null, null, block.heightPx(), text, false);
  }

  private static String columnPointer(int column, Tier tier) {
    return "/columns/" + column + (tier == Tier.LOWER ? "/lower" : "");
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
    return new Cell(0, columns.size(), Tier.BOTH, null, "", block, null, null, null, null, block.heightPx(), text, false);
  }
}
