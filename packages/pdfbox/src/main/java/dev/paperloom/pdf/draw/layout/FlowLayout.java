package dev.paperloom.pdf.draw.layout;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.ComponentPaths;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.table.FlowTable;
import dev.paperloom.pdf.draw.table.FlowTablePages;
import dev.paperloom.pdf.draw.table.FlowTablePages.Slice;
import dev.paperloom.pdf.draw.table.RowPiece;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.trace.TracePageBreak;
import dev.paperloom.pdf.values.Conditions;
import java.util.ArrayList;
import java.util.List;

/**
 * flow の帳票の本体（stack）を、上から流し込んでページに分ける。改ページは Web の印刷（CSS の改ページ）と同じ規則にする。
 *
 * <ul>
 *   <li>stack の中の stack は、中の部品を1つずつ流し込む（途中で改ページできる）
 *   <li>表（table）は行の間で改ページし、次のページの先頭に見出しの行を繰り返す。
 *       見出しと最初の行が入らないときは、表ごと次のページへ送る。1ページより高い行は、文字の行の境で分けて
 *       続きを次のページに描く（{@link FlowTablePages}）。改ページの指定（group・rowBreaks）があれば、それに従う
 *   <li>空白（spacer）は途中で改ページでき、残りを次のページの先頭で空ける。1ページより長い残りは、
 *       さらに次のページへ繰り越す
 *   <li>それ以外の部品（row・text・box など）は途中で分けず、入らなければ次のページへ送る。
 *       1ページより高い部品は、ページの先頭から描き、ページの境で切って続きを次のページに描く
 *       （Chrome の印刷と同じページ数と位置にする。Chrome は画像などの分けられない部品も、ページの境で切って続ける）
 *   <li>部品の間の間隔（gapMm）は、改ページしたところでは空けない
 * </ul>
 *
 * 長さは px（1/64 px に切り捨てた値）で計算する。
 */
public final class FlowLayout {

  private static final double EPSILON_PX = 1e-6;
  /**
   * ページの高さの下限（px）。描ける領域がない用紙（余白が高さの半分以上。検証では layout.out_of_bounds）を
   * 検証を止めて描いても、部品をページに送る処理が終わるようにする。0 以下のページには何も入らず、
   * 送り先のページを作り続けてメモリを使い果たしていた。
   */
  public static final double MIN_PAGE_HEIGHT_PX = 1;

  /** 1ページに描くもの。位置は描ける領域の左上からの px。 */
  sealed interface Item permits Block, TableSlice {}

  /** 部品1つ。path は帳票定義の中の部品の場所（{@link ComponentPaths}）。continued は前のページの続きか。 */
  record Block(
      JsonObject component, String path, double xPx, double yPx, double widthPx, double heightPx, boolean continued)
      implements Item {}

  /** 表の見出しと、その下に描く行（1ページより高い行は、そのページに描く部分）。path は表の場所。continued は前のページの続きか。 */
  record TableSlice(FlowTable table, String path, List<RowPiece> rows, double xPx, double yPx, boolean continued)
      implements Item {}

  /**
   * 枠を1つに決めて描かないもの：途中で改ページする stack・spacer と、when を満たさず描かない部品。描画の記録にだけ使う。
   *
   * @param isVisible 描く部品か
   */
  record Note(JsonObject component, String path, boolean isVisible) {}

  /**
   * 改ページの原因。
   *
   * @param path 原因になった部品の場所
   * @param rowIndex 表の途中の改ページで、次のページの最初の行が一覧の何行目か（0 から）。それ以外では null
   * @param relaxedRules 表の改ページで守れなかった、同じページに置く指定
   */
  public record Break(TracePageBreak.Reason reason, String path, Integer rowIndex, List<String> relaxedRules) {}

  /**
   * 1ページ。
   *
   * @param items 描くもの
   * @param notes 枠を1つに決めて描かないもの。流し込みの途中で、このページにいたときのもの
   * @param cause このページを始めた改ページの原因。本体の最初のページでは null
   */
  record PagePlan(List<Item> items, List<Note> notes, Break cause) {}

  private final DrawContext context;
  private final double pageHeightPx;
  private final List<PagePlan> pages = new ArrayList<>();
  private PagePlan current;
  private double y;
  private double pendingGap;

  private FlowLayout(DrawContext context, double pageHeightPx) {
    this.context = context;
    this.pageHeightPx = Math.max(pageHeightPx, MIN_PAGE_HEIGHT_PX);
    newPage(null);
  }

  /**
   * 本体をページに分ける。
   *
   * @param widthPx 描ける領域の幅
   * @param pageHeightPx 描ける領域の高さ（1ページ）
   * @return ページごとの描くもの。少なくとも1ページ
   */
  static List<List<Item>> paginate(JsonObject body, double widthPx, double pageHeightPx, DrawContext context) {
    return plan(body, widthPx, pageHeightPx, context).stream().map(PagePlan::items).toList();
  }

  /** {@link #paginate} と同じ規則で分け、改ページの原因なども返す。 */
  static List<PagePlan> plan(JsonObject body, double widthPx, double pageHeightPx, DrawContext context) {
    FlowLayout layout = new FlowLayout(context, pageHeightPx);
    if (Conditions.isVisible(body, context.scope())) {
      if ("stack".equals(body.string("type"))) {
        // 画面と同じく、本体の stack も widthMm があればその幅で中を組む（中は途中で改ページできるので流し込む）。
        layout.flowStack(body, ComponentPaths.BODY, 0, body.has("widthMm") ? toPx(body.number("widthMm")) : widthPx);
      } else {
        layout.flowChild(body, ComponentPaths.BODY, 0, widthPx);
      }
    } else {
      layout.note(body, ComponentPaths.BODY, false);
    }
    return layout.pages;
  }

  private void note(JsonObject component, String path, boolean isVisible) {
    current.notes().add(new Note(component, path, isVisible));
  }

  private void flowStack(JsonObject stack, String path, double x, double width) {
    note(stack, path, true);
    double gap = toPx(stack.number("gapMm", Defaults.GAP_MM));
    boolean first = true;
    List<JsonObject> children = stack.objects("children");
    for (int index = 0; index < children.size(); index++) {
      JsonObject child = children.get(index);
      if (!Conditions.isVisible(child, context.scope())) {
        note(child, ComponentPaths.child(path, index), false);
        continue;
      }
      if (!first) {
        pendingGap += gap;
      }
      first = false;
      flowChild(child, ComponentPaths.child(path, index), x, width);
    }
  }

  private void flowChild(JsonObject child, String path, double x, double width) {
    double childWidth = child.has("widthMm") ? toPx(child.number("widthMm")) : width;
    switch (child.string("type")) {
      case "stack" -> {
        if (child.has("heightMm")) {
          place(child, path, x, childWidth, toPx(child.number("heightMm")));
        } else {
          flowStack(child, path, x, childWidth);
        }
      }
      case "table" -> flowTable(child, path, x, childWidth);
      case "spacer" -> {
        note(child, path, true);
        flowSpace(path, toPx(child.number("heightMm", 0)));
      }
      default -> {
        double heightMm = FlexLayout.intrinsicHeight(child, Units.pxToMm(childWidth), context);
        place(child, path, x, childWidth, toPx(heightMm));
      }
    }
  }

  /** 途中で分けない部品を置く。入らなければ次のページへ送る。1ページより高ければ、続きを次のページに描く。 */
  private void place(JsonObject component, String path, double x, double width, double height) {
    double gap = takeGap();
    if (y + gap + height > pageHeightPx + EPSILON_PX && !atPageTop()) {
      newPage(new Break(TracePageBreak.Reason.NO_SPACE, path, null, List.of()));
      gap = 0;
    }
    double top = y + gap;
    current.items().add(new Block(component, path, x, top, width, height, false));
    // ページに入りきらない分は、次のページに部品を上へずらして描く（描ける領域で切るので、続きだけが見える）。
    while (top + height > pageHeightPx + EPSILON_PX) {
      newPage(new Break(TracePageBreak.Reason.TALL_CONTENT, path, null, List.of()));
      top -= pageHeightPx;
      current.items().add(new Block(component, path, x, top, width, height, true));
    }
    y = top + height;
  }

  /** 空白。入りきらない分は次のページの先頭で空け、1ページより長ければさらに次のページへ繰り越す。 */
  private void flowSpace(String path, double height) {
    Break cause = new Break(TracePageBreak.Reason.SPACER, path, null, List.of());
    double gap = takeGap();
    double remaining = pageHeightPx - (y + gap);
    if (height <= remaining + EPSILON_PX) {
      y += gap + height;
      return;
    }
    double carried = remaining > 0 ? height - remaining : height;
    newPage(cause);
    while (carried > pageHeightPx + EPSILON_PX) {
      carried -= pageHeightPx;
      newPage(cause);
    }
    y = carried;
  }

  private void flowTable(JsonObject component, String path, double x, double width) {
    FlowTable table = new FlowTable(component, width, context);
    double gap = takeGap();
    double first = table.firstRowHeightPx();
    if (y + gap + table.headerHeightPx() + first > pageHeightPx + EPSILON_PX && !atPageTop()) {
      newPage(new Break(TracePageBreak.Reason.NO_SPACE, path, null, List.of()));
      gap = 0;
    }
    y += gap;
    List<Slice> slices = FlowTablePages.paginate(table, y, pageHeightPx);
    if (!atPageTop() && slices.size() > 1 && slices.get(1).isRelaxedForSpace()) {
      // 同じページに置く指定を守れる場所が表の前にしかなければ、Chrome と同じく、表ごと次のページへ送る。
      newPage(new Break(TracePageBreak.Reason.NO_SPACE, path, null, List.of()));
      slices = FlowTablePages.paginate(table, y, pageHeightPx);
    }
    for (int index = 0; index < slices.size(); index++) {
      Slice slice = slices.get(index);
      if (index > 0) {
        newPage(new Break(slice.reason(), path, slice.rowIndex(), slice.relaxedRules()));
      }
      current.items().add(new TableSlice(table, path, slice.pieces(), x, y, index > 0));
      y += table.headerHeightPx();
      for (RowPiece piece : slice.pieces()) {
        y += piece.heightPx();
      }
    }
  }

  private double takeGap() {
    double gap = pendingGap;
    pendingGap = 0;
    return atPageTop() ? 0 : gap;
  }

  private boolean atPageTop() {
    return current.items().isEmpty() && y <= EPSILON_PX;
  }

  /** @param cause 改ページの原因。本体の最初のページでは null */
  private void newPage(Break cause) {
    current = new PagePlan(new ArrayList<>(), new ArrayList<>(), cause);
    pages.add(current);
    y = 0;
    pendingGap = 0;
  }

  private static double toPx(double mm) {
    return LineMetrics.mmToLayoutUnit(mm);
  }
}
