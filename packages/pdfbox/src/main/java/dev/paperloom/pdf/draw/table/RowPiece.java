package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.draw.table.FlowTableCells.Cell;
import dev.paperloom.pdf.draw.table.FlowTableCells.Tier;
import dev.paperloom.pdf.draw.table.FlowTableHeader.TierLine;
import dev.paperloom.pdf.draw.table.FlowTableHeader.VerticalGap;
import java.util.ArrayList;
import java.util.List;

/**
 * 流し込み型の表（{@link FlowTable}）の1ページに描く、1行の全部か一部。1ページより高い行は、ページごとの部分に分ける
 * （{@link FlowTableRowSplit}）。
 *
 * @param index 一覧の何件目か（0 から。偶数件目の背景 stripeFill に使う）。グループの見出しでは、このページで下に続く行
 * @param row 元の行（背景と文字の色）
 * @param cells 描くセルと、その中身の上端の位置
 * @param heightPx この部分の高さ
 * @param bottomBorderPx 下の罫線の太さ（行の途中で分けた部分では 0）
 * @param tierLineTopPx 部分の上端から、上段と下段の間の罫線の上端まで（この部分に線がなければ負）
 * @param continued 前のページで描き始めた行の続きか
 * @param complete 行がこの部分で終わるか（表の外枠だけを引く outer で、下の線を引くかを決める）
 */
public record RowPiece(
    int index,
    FlowTableRow row,
    List<PlacedCell> cells,
    double heightPx,
    double bottomBorderPx,
    double tierLineTopPx,
    boolean continued,
    boolean complete) {

  /**
   * 描くセル。
   *
   * @param topPx 部分の上端から、セルの中身（文字かバーコード）の上端まで
   */
  record PlacedCell(Cell cell, double topPx) {}

  /** 上段と下段の間の横線。下段のセルのある列にだけ引く。 */
  List<TierLine> tierLines() {
    if (tierLineTopPx < 0) {
      return List.of();
    }
    return ColumnRun.join(
            row.cells().stream()
                .filter(cell -> cell.tier() == Tier.LOWER)
                .map(cell -> new ColumnRun(cell.column(), cell.endColumn())))
        .stream()
        .map(run -> new TierLine(run, tierLineTopPx))
        .toList();
  }

  /** 列をまたぐセル（グループの見出し・横に結合したセル）の、縦の罫線を引かない範囲。空の表の文言には引く。 */
  List<VerticalGap> gaps() {
    return row.cells().stream()
        .filter(cell -> cell.endColumn() - cell.column() > 1 && (isGroupHeader() || !row.spanning()))
        .map(cell -> new VerticalGap(cell.column(), cell.endColumn(), 0, heightPx))
        .toList();
  }

  boolean isGroupHeader() {
    return row.groupHeader() != null;
  }

  /** 前のページで描いたグループの見出しを、もう一度描くもの。 */
  RowPiece asContinued() {
    return new RowPiece(index, row, cells, heightPx, bottomBorderPx, tierLineTopPx, true, complete);
  }

  /**
   * 行の全部。
   *
   * @param grid セルの余白と、縦の揃えを決めるもの
   */
  static RowPiece whole(int index, FlowTableRow row, FlowTableGrid grid) {
    List<PlacedCell> cells = new ArrayList<>();
    for (Cell cell : row.cells()) {
      double top = cell.tier() == Tier.LOWER ? row.lowerContentTopPx() : grid.paddingPx();
      double end =
          cell.tier() == Tier.UPPER
              ? row.upperHeightPx() - grid.tierBorderHalfPx()
              : row.heightPx() - row.bottomBorderPx();
      cells.add(new PlacedCell(cell, grid.contentTopPx(top, end - grid.paddingPx(), cell.contentHeightPx())));
    }
    return new RowPiece(index, row, cells, row.heightPx(), row.bottomBorderPx(), row.tierLineTopPx(), false, true);
  }
}
