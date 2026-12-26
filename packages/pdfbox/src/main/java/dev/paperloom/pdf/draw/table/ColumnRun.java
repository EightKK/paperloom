package dev.paperloom.pdf.draw.table;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 段の間の横線を引く、続いた列の範囲。隣り合うセルの下の線を継ぎ目なく引くため、続く範囲を1本にまとめる
 * （table と fixedTable で同じ）。
 *
 * @param first 範囲の最初の列
 * @param end 範囲の最後の列の次（列の境目の位置の添字にすると、範囲の右端になる）
 */
record ColumnRun(int first, int end) {

  /** 左右に続く範囲をまとめて、左から順に返す。 */
  static List<ColumnRun> join(Stream<ColumnRun> ranges) {
    List<ColumnRun> runs = new ArrayList<>();
    for (ColumnRun range : ranges.sorted(Comparator.comparingInt(ColumnRun::first)).toList()) {
      if (!runs.isEmpty() && runs.getLast().end() == range.first()) {
        runs.set(runs.size() - 1, new ColumnRun(runs.getLast().first(), range.end()));
      } else {
        runs.add(range);
      }
    }
    return runs;
  }
}
