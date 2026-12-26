package dev.paperloom.pdf.draw.table;

import java.util.List;

/**
 * 固定行数の表（fixedTable）の列の hideRepeated で、表示しないセルを決める（core の findRepeatedCells と同じ規則）。
 *
 * <ul>
 *   <li>hideRepeated の列で、前の行と同じ表示の文字なら隠す
 *   <li>ページの最初の行は隠さない
 *   <li>左にある hideRepeated の列のどれかを表示した行では、同じ文字でも表示する
 *   <li>空のセルは隠さない。空のセルは「表示した」ものとして扱い、続く列は表示する
 *   <li>下段のある列は、上段と下段の両方が前の行と同じときに隠し、両方が空のときに空のセルとして扱う
 *   <li>横に結合したセルの範囲に入る列（null）は、別の値を「表示した」ものとして扱う
 * </ul>
 */
final class RepeatedCells {

  private RepeatedCells() {}

  /**
   * @param hideRepeated 列ごとの hideRepeated
   * @param rows 1ページ分の、行ごと・列ごとの表示する文字（バーコードの列は値）。セルは段の文字の並びで、
   *     下段のない列は [上段]、下段のある列は [上段, 下段]。横に結合したセルの範囲に入る列は null
   * @return 行ごと・列ごとの、隠すかどうか（下段のある列は上段と下段をまとめて隠す）
   */
  static boolean[][] find(boolean[] hideRepeated, List<List<List<String>>> rows) {
    boolean[][] hidden = new boolean[rows.size()][];
    for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
      List<List<String>> cells = rows.get(rowIndex);
      List<List<String>> previous = rowIndex == 0 ? null : rows.get(rowIndex - 1);
      boolean groupContinued = previous != null;
      hidden[rowIndex] = new boolean[cells.size()];
      for (int column = 0; column < cells.size(); column++) {
        if (column >= hideRepeated.length || !hideRepeated[column]) {
          continue;
        }
        List<String> parts = cells.get(column);
        if (parts == null) {
          groupContinued = false;
          continue;
        }
        boolean isEmpty = parts.stream().allMatch(String::isEmpty);
        boolean isHidden = groupContinued && !isEmpty && parts.equals(previous.get(column));
        groupContinued = isHidden;
        hidden[rowIndex][column] = isHidden;
      }
    }
    return hidden;
  }
}
