package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.draw.table.FlowTableCells.Cell;
import dev.paperloom.pdf.draw.table.HeaderCells.HeaderCell;
import dev.paperloom.pdf.draw.table.RowPiece.PlacedCell;
import dev.paperloom.pdf.draw.table.SpannedRowHeights.SpannedCell;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 流し込み型の表（{@link FlowTable}）の列の見出し。まとめの見出しと2段の明細で、何段かの行に分かれる
 * （{@link HeaderCells}）。段の高さは {@link SpannedRowHeights} で決める。
 *
 * <p>見出しの上下の罫線（none のほかは、表の外枠か見出しの下の線）は、半分がセルに入る。見出しの高さには、Java の行の
 * 位置の持ち方に合わせて、表の上の罫線の外側の半分と、最初の行に入る見出しの下の罫線の半分も含める。
 *
 * @param piece 見出しの全部
 * @param tierLines 段の間の横線
 * @param gaps まとめの見出しの中の、縦の罫線を引かない範囲
 */
record FlowTableHeader(RowPiece piece, List<TierLine> tierLines, List<VerticalGap> gaps) {

  /** 段の間の横線。topPx は見出しか行の上端から、線の上端まで。 */
  record TierLine(ColumnRun run, double topPx) {}

  /** 列の境 column+1〜endColumn-1 に、縦の罫線を引かない範囲。位置は見出しか行の上端から。 */
  record VerticalGap(int column, int endColumn, double topPx, double bottomPx) {}

  double heightPx() {
    return piece.heightPx();
  }

  static FlowTableHeader of(JsonObject table, FlowTableGrid grid, FlowTableCells cells) {
    int rowCount = HeaderCells.rowCount(table);
    // 下段の見出しは、描画の記録で上段の見出しの後に並べる。
    List<HeaderCell> headers =
        HeaderCells.of(table).stream().sorted(Comparator.comparing(HeaderCell::isLower)).toList();
    double edge = grid.headerBorderPx() / 2;
    double tier = grid.tierBorderHalfPx();
    TextStyle style = cells.headerStyle();
    List<Cell> contents = headers.stream().map(header -> cells.header(header, style)).toList();
    double[] tops = rowTops(headers, contents, rowCount, grid, edge, tier);
    List<PlacedCell> placed = new ArrayList<>();
    List<VerticalGap> gaps = new ArrayList<>();
    for (int index = 0; index < headers.size(); index++) {
      HeaderCell header = headers.get(index);
      double inset = header.row() == 0 ? edge : tier;
      double top = edge + tops[header.row()] + inset;
      double bottom = edge + tops[header.endRow()] - (header.endRow() == rowCount ? edge : tier);
      Cell cell = contents.get(index);
      placed.add(
          new PlacedCell(
              cell, grid.contentTopPx(top + grid.paddingPx(), bottom - grid.paddingPx(), cell.contentHeightPx())));
      if (header.endColumn() - header.column() > 1) {
        gaps.add(new VerticalGap(header.column(), header.endColumn(), top, edge + tops[header.endRow()] + tier));
      }
    }
    double height = edge + tops[rowCount] + edge;
    FlowTableRow row = FlowTableRow.single(contents, height, false, grid.headerBorderPx(), null);
    RowPiece piece = new RowPiece(-1, row, placed, height, grid.headerBorderPx(), -1, false, true);
    return new FlowTableHeader(piece, tierLines(headers, tops, rowCount, edge, tier), gaps);
  }

  /** 段ごとの行の上端（最初の行の上端から）。最後に、見出しの下端を加える。 */
  private static double[] rowTops(
      List<HeaderCell> headers, List<Cell> contents, int rowCount, FlowTableGrid grid, double edge, double tier) {
    double[] heights = new double[rowCount];
    List<SpannedCell> spanned = new ArrayList<>();
    for (int index = 0; index < headers.size(); index++) {
      HeaderCell header = headers.get(index);
      double top = header.row() == 0 ? edge : tier;
      double bottom = header.endRow() == rowCount ? edge : tier;
      double height = top + grid.paddingPx() * 2 + contents.get(index).contentHeightPx() + bottom;
      if (header.endRow() - header.row() == 1) {
        heights[header.row()] = Math.max(heights[header.row()], height);
      } else {
        spanned.add(new SpannedCell(header.row(), header.endRow(), height));
      }
    }
    heights = SpannedRowHeights.distribute(heights, spanned);
    double[] tops = new double[rowCount + 1];
    for (int row = 0; row < rowCount; row++) {
      tops[row + 1] = tops[row] + heights[row];
    }
    return tops;
  }

  /** 段の間の横線。その段で終わるセルの下にだけ引く。 */
  private static List<TierLine> tierLines(
      List<HeaderCell> headers, double[] tops, int rowCount, double edge, double tier) {
    List<TierLine> lines = new ArrayList<>();
    for (int row = 1; tier > 0 && row < rowCount; row++) {
      int end = row;
      double top = edge + tops[row] - tier;
      ColumnRun.join(
              headers.stream()
                  .filter(header -> header.endRow() == end)
                  .map(header -> new ColumnRun(header.column(), header.endColumn())))
          .forEach(run -> lines.add(new TierLine(run, top)));
    }
    return lines;
  }
}
