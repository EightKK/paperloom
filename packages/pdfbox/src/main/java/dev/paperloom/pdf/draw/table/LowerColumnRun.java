package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.json.JsonObject;
import java.util.ArrayList;
import java.util.List;

/**
 * 2段の明細の表で、下段（lower）のある列が続く範囲。上段と下段の間の横線は、この範囲ごとに1本ずつ引く
 * （隣り合う列の線を継ぎ目なく引くため。table と fixedTable で同じ）。
 *
 * @param first 範囲の最初の列
 * @param end 範囲の最後の列の次（列の境目の位置の添字にすると、範囲の右端になる）
 */
record LowerColumnRun(int first, int end) {

  /** 下段のある列が続く範囲を、左から順に返す。 */
  static List<LowerColumnRun> of(List<JsonObject> columns) {
    List<LowerColumnRun> runs = new ArrayList<>();
    for (int start = 0; start < columns.size(); start++) {
      if (!columns.get(start).has("lower")) {
        continue;
      }
      int last = start;
      while (last + 1 < columns.size() && columns.get(last + 1).has("lower")) {
        last++;
      }
      runs.add(new LowerColumnRun(start, last + 1));
      start = last;
    }
    return runs;
  }
}
