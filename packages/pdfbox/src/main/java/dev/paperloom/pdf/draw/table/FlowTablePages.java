package dev.paperloom.pdf.draw.table;

import java.util.ArrayList;
import java.util.List;

/**
 * flow の帳票の表（{@link FlowTable}）の行を、ページに分ける。Chrome の印刷（表の行の break-inside: avoid と、
 * 見出しの繰り返し）と同じ規則にする。
 *
 * <ul>
 *   <li>行は途中で分けず、ページに入らなければ、行の間で改ページして次のページへ送る。次のページには見出しを繰り返す
 *   <li>ページの最初の行（見出しのすぐ下）でも入らない、1ページより高い行は、文字の行の境でページごとの部分に分け、
 *       続きを次のページの見出しの下に描く（{@link FlowTableRowSplit}）。分けた行の後の行は、その続きの下から並べる
 * </ul>
 */
public final class FlowTablePages {

  private static final double EPSILON_PX = 1e-6;

  private FlowTablePages() {}

  /**
   * 表の行をページに分ける。
   *
   * @param topPx 最初のページで表（見出し）を置く位置（描ける領域の上端から）
   * @param pageHeightPx ページの描ける領域の高さ
   * @return ページごとに、見出しの下に描く行（の部分）。2ページ目からは、表をページの先頭に置く
   */
  public static List<List<RowPiece>> paginate(FlowTable table, double topPx, double pageHeightPx) {
    List<List<RowPiece>> pages = new ArrayList<>();
    List<RowPiece> page = new ArrayList<>();
    pages.add(page);
    double y = topPx + table.headerHeightPx();
    for (int index = 0; index < table.rowCount(); index++) {
      double height = table.rowHeightPx(index);
      if (y + height > pageHeightPx + EPSILON_PX && !page.isEmpty()) {
        page = new ArrayList<>();
        pages.add(page);
        y = table.headerHeightPx();
      }
      boolean tall = y + height > pageHeightPx + EPSILON_PX && table.canSplit(pageHeightPx);
      List<RowPiece> pieces = tall ? table.split(index, y, pageHeightPx) : List.of(table.piece(index));
      for (int part = 0; part < pieces.size(); part++) {
        if (part > 0) {
          page = new ArrayList<>();
          pages.add(page);
          y = table.headerHeightPx();
        }
        page.add(pieces.get(part));
        y += pieces.get(part).heightPx();
      }
    }
    return pages;
  }
}
