package dev.paperloom.pdf.draw.layout;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.ComponentDrawer;
import dev.paperloom.pdf.draw.ComponentPaths;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.table.FlowTable;
import dev.paperloom.pdf.draw.table.RowPiece;
import dev.paperloom.pdf.draw.text.TextPainter;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.validation.Issue;
import java.util.List;

/**
 * flow の帳票を描く。先に全部のページに分けてから（総ページ数が決まってから）1ページずつ描く。
 */
public final class FlowDrawer {

  /** 1ページ分の描くもの。 */
  public static final class Page {

    private final FlowLayout.PagePlan plan;

    private Page(FlowLayout.PagePlan plan) {
      this.plan = plan;
    }

    /** このページを始めた改ページの原因。本体の最初のページでは null。 */
    public FlowLayout.Break cause() {
      return plan.cause();
    }
  }

  /** ページの高さの下限（px）。描ける領域がない用紙でも、ページ分けが終わるようにする。 */
  public static final double MIN_PAGE_HEIGHT_PX = FlowLayout.MIN_PAGE_HEIGHT_PX;

  /**
   * 用紙1枚で内容を並べられる高さ（px）。Chrome は、用紙の高さを 1/64 px の単位に丸め、余白を同じ単位に切り捨ててから、
   * 差を px の整数に切り上げる（Chrome で印刷して測った規則。値は FlowPageAreaTest）。1px でも違うと、行の数が
   * ちょうど境目の帳票で、改ページの位置がブラウザと変わる。
   */
  public static double pageAreaHeightPx(double paperHeightMm, double marginMm) {
    double units = LineMetrics.LAYOUT_UNITS_PER_PX;
    double paperPx = Math.round(Units.mmToPx(paperHeightMm) * units) / units;
    return Math.ceil(paperPx - LineMetrics.mmToLayoutUnit(marginMm) * 2);
  }

  private FlowDrawer() {}

  /**
   * 本体をページに分ける。context の canvas は使わない（null でよい）。
   *
   * @param widthMm 描ける領域の幅
   * @param heightPx 描ける領域の高さ（px）
   */
  public static List<Page> paginate(JsonObject body, double widthMm, double heightPx, DrawContext context) {
    double widthPx = LineMetrics.mmToLayoutUnit(widthMm);
    return FlowLayout.plan(body, widthPx, heightPx, context).stream().map(Page::new).toList();
  }

  /** 1ページを描く。area は描ける領域（mm）。はみ出しは切る。 */
  public static void draw(Page page, Rect area, DrawContext context) {
    Canvas canvas = context.canvas();
    canvas.save();
    canvas.clip(area);
    traceNotes(page.plan.notes(), context);
    for (FlowLayout.Item item : page.plan.items()) {
      switch (item) {
        case FlowLayout.Block block -> {
          context.trace().blockContinued(block.continued());
          ComponentDrawer.draw(
              block.component(),
              block.path(),
              new Rect(
                  area.x() + Units.pxToMm(block.xPx()),
                  area.y() + Units.pxToMm(block.yPx()),
                  Units.pxToMm(block.widthPx()),
                  Units.pxToMm(block.heightPx())),
              context);
          context.trace().blockContinued(false);
        }
        case FlowLayout.TableSlice slice -> drawTable(slice, area, context);
      }
    }
    canvas.restore();
  }

  private static void drawTable(FlowLayout.TableSlice slice, Rect area, DrawContext context) {
    FlowTable table = slice.table();
    double heightPx = table.headerHeightPx();
    for (RowPiece piece : slice.rows()) {
      heightPx += piece.heightPx();
      if (table.isTooTall(piece, Units.mmToPx(area.height()))) {
        context.report(tooTall(slice.path(), piece.index()));
      }
    }
    double x = area.x() + Units.pxToMm(slice.xPx());
    double y = area.y() + Units.pxToMm(slice.yPx());
    context.trace().continued(slice.continued());
    context
        .trace()
        .component(
            table.component(),
            slice.path(),
            new Rect(x, y, Units.pxToMm(table.widthPx()), Units.pxToMm(heightPx)));
    table.draw(context, slice.path(), slice.rows(), x, y);
  }

  /** 改ページの指定がある表の、1行だけで1ページに収まらない行。ブラウザの診断（table-row-height.ts）と同じ文。 */
  private static Issue tooTall(String path, int rowIndex) {
    return Issue.error(
        "render.row_too_tall",
        path,
        "一覧の " + (rowIndex + 1) + " 行目が、1行だけで1ページに収まりません。改ページの指定（group・rowBreaks）がある表では、"
            + "見出しを除いた1ページの高さに収まる長さにしてください");
  }

  private static void traceNotes(List<FlowLayout.Note> notes, DrawContext context) {
    for (FlowLayout.Note note : notes) {
      if (note.isVisible()) {
        context.trace().component(note.component(), note.path(), null);
      } else {
        context.trace().hidden(note.component(), note.path());
      }
    }
  }

  /**
   * ページ番号を用紙の余白に描く（CSS の @page の余白の領域と同じ位置）。
   * 上下の余白の中央の高さに、left は描ける領域の左端、center は用紙の中央、right は描ける領域の右端に揃える。
   *
   * @param pageNumber pagination.pageNumber の指定
   * @param paperWidthMm 用紙の幅
   * @param paperHeightMm 用紙の高さ
   * @param marginMm 用紙の余白
   */
  public static void drawPageNumber(
      JsonObject pageNumber,
      int number,
      int count,
      double paperWidthMm,
      double paperHeightMm,
      double marginMm,
      DrawContext context) {
    String text = "current".equals(pageNumber.string("format", Defaults.PAGE_NUMBER_FORMAT)) ? String.valueOf(number) : number + " / " + count;
    TextStyle style =
        new TextStyle(context.font(), false, pageNumber.number("fontPt", Defaults.PAGE_NUMBER_FONT_PT), NORMAL_LINE_HEIGHT, 0);
    double widthPx = TextBlock.maxContentWidthPx(text, style, context.fonts());
    TextBlock block = TextBlock.layout(text, style, context.fonts(), widthPx, false, "left");
    String position = pageNumber.string("position");
    double widthMm = Units.pxToMm(widthPx);
    // 用紙の大きさと余白は px の整数に丸めて、余白の領域を決める（Web の印刷と同じ規則）。
    double paperMm = Units.snapToPxMm(paperWidthMm);
    double edgeMm = Units.snapToPxMm(marginMm);
    double x =
        position.endsWith("left")
            ? edgeMm
            : position.endsWith("center") ? (paperMm - widthMm) / 2 : paperMm - edgeMm - widthMm;
    double top = position.startsWith("top") ? 0 : paperHeightMm - marginMm;
    double y = top + (marginMm - Units.pxToMm(block.heightPx())) / 2;
    // ブラウザの記録は、帳票に1つあることだけを示す。2ページ目からは繰り返しとして、数を比べられるようにする。
    context.trace().continued(number > 1);
    Rect bounds = new Rect(x, y, widthMm, Units.pxToMm(block.heightPx()));
    context.trace().part("pageNumber", ComponentPaths.PAGE_NUMBER, pageNumber, bounds);
    context.trace().text(text, block);
    context.trace().continued(false);
    TextPainter.paint(context, ComponentPaths.PAGE_NUMBER, block, x, y, 0, pageNumber.string("color", Defaults.PAGE_NUMBER_COLOR));
  }

  /** ページ番号の行の高さ（文字の大きさに対する倍率。CSS の line-height: normal に近い値）。 */
  private static final double NORMAL_LINE_HEIGHT = 1.0;
}
