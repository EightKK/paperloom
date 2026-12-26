package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.trace.TracePageBreak.Reason;
import java.util.ArrayList;
import java.util.List;

/**
 * flow の帳票の表（{@link FlowTable}）の行を、ページに分ける。Chrome の印刷（表の行の break-inside: avoid、見出しの繰り返し、
 * グループと行の break-before・break-inside）と同じ規則にする。
 *
 * <ul>
 *   <li>行は途中で分けず、ページに入らなければ、行の間で改ページして次のページへ送る。次のページには見出しを繰り返し、
 *       グループの途中ならグループの見出しも繰り返す
 *   <li>改ページする場所は、同じページに置く指定（{@link FlowTableGroups#relaxedBefore}）を破らない場所のうち、
 *       いちばん後ろの場所にする。なければ、グループを1ページにまとめる指定を破り、それでもなければ行の同居の指定を破る
 *   <li>ページの最初の行（見出しのすぐ下）でも入らない、1ページより高い行は、文字の行の境でページごとの部分に分け、
 *       続きを次のページの見出しの下に描く（{@link FlowTableRowSplit}）。分けた行の後の行は、その続きの下から並べる
 * </ul>
 */
public final class FlowTablePages {

  private static final double EPSILON_PX = 1e-6;

  /**
   * 1ページに描く、表の一部。
   *
   * @param pieces 列の見出しの下に描く、グループの見出しと行（の部分）
   * @param reason このページを始めた改ページの理由。最初のページでは null
   * @param rowIndex このページの最初の行が一覧の何行目か
   * @param relaxedRules この改ページで守れなかった、同じページに置く指定
   */
  public record Slice(List<RowPiece> pieces, Reason reason, int rowIndex, List<String> relaxedRules) {

    /** ページに入らないために、同じページに置く指定を守れなかったか。 */
    public boolean isRelaxedForSpace() {
      return reason == Reason.NO_SPACE && !relaxedRules.isEmpty();
    }
  }

  private final FlowTable table;
  private final FlowTableGroups groups;
  private final double pageHeightPx;
  private final List<Slice> slices = new ArrayList<>();
  private double y;

  private FlowTablePages(FlowTable table, double topPx, double pageHeightPx) {
    this.table = table;
    this.groups = table.groups();
    this.pageHeightPx = pageHeightPx;
    slices.add(new Slice(new ArrayList<>(), null, 0, List.of()));
    y = topPx + table.headerHeightPx();
  }

  /**
   * 表の行をページに分ける。
   *
   * @param topPx 最初のページで表（見出し）を置く位置（描ける領域の上端から）
   * @param pageHeightPx ページの描ける領域の高さ
   * @return ページごとの部分。2ページ目からは、表をページの先頭に置く
   */
  public static List<Slice> paginate(FlowTable table, double topPx, double pageHeightPx) {
    FlowTablePages pages = new FlowTablePages(table, topPx, pageHeightPx);
    int index = 0;
    while (index < table.rowCount()) {
      index = pages.place(index);
    }
    return pages.slices;
  }

  /** 行を1つ置く。改ページする場所を前の行に戻したときは、そこから置き直す。次に置く行の番号を返す。 */
  private int place(int index) {
    boolean isPageTop = pieces().isEmpty();
    if (!isPageTop && table.isGrouping() && groups.isForced(index)) {
      newPage(Reason.FORCED, index);
      isPageTop = true;
    }
    double height = groupHeaderHeightPx(index, isPageTop) + table.rowHeightPx(index);
    if (!isPageTop && overflows(height)) {
      int breakRow = table.isGrouping() ? breakRow(index) : index;
      pieces().removeIf(piece -> piece.index() >= breakRow);
      newPage(Reason.NO_SPACE, breakRow);
      return breakRow;
    }
    if (groupHeaderHeightPx(index, isPageTop) > 0) {
      addPiece(table.groupHeaderPiece(index, !groups.isFirst(index)));
    }
    if (overflows(table.rowHeightPx(index)) && table.canSplit(index, pageHeightPx)) {
      placeTall(index);
    } else {
      addPiece(table.piece(index));
    }
    return index + 1;
  }

  /** 1ページより高い行を、ページごとの部分に分けて置く。 */
  private void placeTall(int index) {
    List<RowPiece> parts = table.split(index, y, pageHeightPx);
    addPiece(parts.getFirst());
    for (RowPiece part : parts.subList(1, parts.size())) {
      newPage(Reason.TALL_CONTENT, index);
      if (table.isGrouping() && groups.hasHeader(index)) {
        addPiece(table.groupHeaderPiece(index, true));
      }
      addPiece(part);
    }
  }

  /**
   * index の行が入らないときに、どの行の前で改ページするか。このページの2行目から index までのうち、指定を破らない
   * いちばん後ろの行。なければ、グループの中で行の同居の指定を破らない行、それもなければ index の行。
   */
  private int breakRow(int index) {
    int pageFirst = pieces().getFirst().index();
    for (int row = index; row > pageFirst; row--) {
      if (groups.relaxedBefore(row).isEmpty()) {
        return row;
      }
    }
    for (int row = index; row > pageFirst; row--) {
      if (!groups.isKeptWithPrevious(row)) {
        return row;
      }
    }
    return index;
  }

  private double groupHeaderHeightPx(int index, boolean isPageTop) {
    boolean needed = table.isGrouping() && groups.hasHeader(index) && (isPageTop || groups.isFirst(index));
    return needed ? table.groupHeaderHeightPx(index) : 0;
  }

  private boolean overflows(double heightPx) {
    return y + heightPx > pageHeightPx + EPSILON_PX;
  }

  private List<RowPiece> pieces() {
    return slices.getLast().pieces();
  }

  private void addPiece(RowPiece piece) {
    pieces().add(piece);
    y += piece.heightPx();
  }

  private void newPage(Reason reason, int rowIndex) {
    boolean isRowStart = reason != Reason.TALL_CONTENT;
    List<String> relaxed = table.isGrouping() && isRowStart ? groups.relaxedBefore(rowIndex) : List.of();
    slices.add(new Slice(new ArrayList<>(), reason, rowIndex, relaxed));
    y = table.headerHeightPx();
  }
}
