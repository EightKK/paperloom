package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.text.LineMetrics;
import java.util.ArrayList;
import java.util.List;

/**
 * 表の行（tr）の高さを、段をまたぐセル（rowspan）の高さに合わせて広げる。Chrome の表の規則と同じにする
 * （期待値は Chrome で測ったもので、SpannedRowHeightsTest で突き合わせている）。
 *
 * <ul>
 *   <li>中に入れ子になる小さい範囲のセルから順に、行の高さの合計で足りない分を行に割り振る
 *   <li>範囲の2段目から後に、段をまたぐ別のセルの始まる行があれば、その行だけに等しく割り振る
 *   <li>なければ、空でない行に、今の高さの比で割り振る。どの行も空なら、最後の行に全部を足す
 *   <li>割り振りは 1/64 px（LayoutUnit）に切り捨て、残りを最後の行に足す
 * </ul>
 */
final class SpannedRowHeights {

  /** 段をまたぐセル。行は 0 から数え、endRow は最後の次。 */
  record SpannedCell(int row, int endRow, double heightPx) {

    private boolean isInside(SpannedCell other) {
      return row >= other.row && endRow <= other.endRow && !(row == other.row && endRow == other.endRow);
    }
  }

  private SpannedRowHeights() {}

  /**
   * 行の高さを決める。
   *
   * @param rowHeightsPx 1つの行だけに置くセルから決めた、行ごとの高さ（そのようなセルのない行は 0）
   * @param cells 段をまたぐセル
   * @return 行ごとの高さ
   */
  static double[] distribute(double[] rowHeightsPx, List<SpannedCell> cells) {
    double[] heights = rowHeightsPx.clone();
    boolean[] starts = new boolean[heights.length];
    cells.forEach(cell -> starts[cell.row()] = true);
    for (SpannedCell cell : sorted(cells)) {
      double excess = cell.heightPx();
      for (int row = cell.row(); row < cell.endRow(); row++) {
        excess -= heights[row];
      }
      if (excess > 0) {
        grow(heights, cell, toLayoutUnits(excess), starts);
      }
    }
    return heights;
  }

  private static void grow(double[] heights, SpannedCell cell, long excess, boolean[] starts) {
    List<Integer> targets = new ArrayList<>();
    for (int row = cell.row() + 1; row < cell.endRow(); row++) {
      if (starts[row]) {
        targets.add(row);
      }
    }
    boolean isEven = !targets.isEmpty();
    for (int row = cell.row(); !isEven && row < cell.endRow(); row++) {
      if (heights[row] > 0) {
        targets.add(row);
      }
    }
    if (targets.isEmpty()) {
      targets.add(cell.endRow() - 1);
    }
    long total = targets.stream().mapToLong(row -> toLayoutUnits(heights[row])).sum();
    long rest = excess;
    for (int row : targets.subList(0, targets.size() - 1)) {
      long share = isEven ? excess / targets.size() : excess * toLayoutUnits(heights[row]) / total;
      heights[row] += (double) share / LineMetrics.LAYOUT_UNITS_PER_PX;
      rest -= share;
    }
    heights[targets.getLast()] += (double) rest / LineMetrics.LAYOUT_UNITS_PER_PX;
  }

  /** 入れ子の内側のセルを先に、同じ範囲なら高いセルを先に、ほかは上の行から始まるセルを先にする。 */
  private static List<SpannedCell> sorted(List<SpannedCell> cells) {
    List<SpannedCell> result = new ArrayList<>(cells);
    result.sort(
        (a, b) -> {
          if (a.isInside(b)) {
            return -1;
          }
          if (b.isInside(a)) {
            return 1;
          }
          return a.row() != b.row() ? Integer.compare(a.row(), b.row()) : Double.compare(b.heightPx(), a.heightPx());
        });
    return result;
  }

  private static long toLayoutUnits(double px) {
    return Math.round(px * LineMetrics.LAYOUT_UNITS_PER_PX);
  }
}
