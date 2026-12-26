package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 表の列の範囲（まとめの見出し headerGroups と、行の書式の横の結合 mergedCells）を確かめる
 * （core の validation/rules/table-span-rule.ts と同じ規則・同じ順）。
 *
 * <ul>
 *   <li>範囲が表の列の中にあり、最初の列が最後の列より後ろでないこと（結合は2列以上）
 *   <li>同じ段の見出しどうし・同じ行の書式の結合どうしの範囲が重ならないこと
 *   <li>下の段の見出しが、上の段の見出しの境をまたがないこと
 * </ul>
 */
public final class TableSpanRule {

  private TableSpanRule() {}

  /** 列の範囲（1 から数え、最後の列も含む）と、それを書いた場所。 */
  private record ColumnRange(int from, int to, String path) {

    static ColumnRange of(ColumnCell cell) {
      return new ColumnRange(cell.cell().integer("fromColumn", 1), cell.cell().integer("toColumn", 1), cell.path());
    }

    boolean isValid(int columnCount, int minColumns) {
      return to - from + 1 >= minColumns && to <= columnCount;
    }

    boolean overlaps(ColumnRange other) {
      return from <= other.to && other.from <= to;
    }

    boolean contains(ColumnRange other) {
      return from <= other.from && other.to <= to;
    }

    String text() {
      return from + "〜" + to + " 列目";
    }
  }

  public static List<Issue> check(List<ComponentVisit> visits) {
    List<Issue> issues = new ArrayList<>();
    for (ComponentVisit visit : visits) {
      if (!"table".equals(visit.type()) && !"fixedTable".equals(visit.type())) {
        continue;
      }
      JsonObject table = visit.component();
      int columnCount = table.objects("columns").size();
      List<List<ColumnRange>> tiers =
          ColumnCell.headerGroupsOf(table, visit.path()).stream()
              .map(tier -> tier.stream().map(ColumnRange::of).toList())
              .toList();
      tiers.forEach(tier -> issues.addAll(ranges(tier, columnCount, 1)));
      issues.addAll(nesting(tiers, columnCount));
      mergedRanges(table, visit.path()).forEach(merged -> issues.addAll(ranges(merged, columnCount, 2)));
    }
    return issues;
  }

  /** 行の書式ごとの、横に結合したセルの範囲。 */
  private static Iterable<List<ColumnRange>> mergedRanges(JsonObject table, String path) {
    Map<Integer, List<ColumnRange>> byStyle = new TreeMap<>();
    for (ColumnCell cell : ColumnCell.mergedOf(table, path)) {
      int style = Integer.parseInt(cell.path().substring((path + "/rowStyles/").length()).split("/")[0]);
      byStyle.computeIfAbsent(style, key -> new ArrayList<>()).add(ColumnRange.of(cell));
    }
    return byStyle.values();
  }

  /** 1つの段（1つの行の書式）の範囲が、列の中にあり、互いに重ならないか。範囲の誤ったものは、重なりを確かめない。 */
  private static List<Issue> ranges(List<ColumnRange> ranges, int columnCount, int minColumns) {
    List<Issue> issues = new ArrayList<>();
    for (int index = 0; index < ranges.size(); index++) {
      ColumnRange range = ranges.get(index);
      if (!range.isValid(columnCount, minColumns)) {
        issues.add(invalidRange(range, columnCount, minColumns));
        continue;
      }
      ranges.subList(0, index).stream()
          .filter(earlier -> earlier.isValid(columnCount, minColumns) && earlier.overlaps(range))
          .findFirst()
          .ifPresent(other -> issues.add(overlap(range, range.text() + "が、" + other.text() + "の指定と重なっています")));
    }
    return issues;
  }

  /** 下の段の見出しが、上の段の見出しの範囲に収まるか、上の段の見出しのない列だけにあるか。 */
  private static List<Issue> nesting(List<List<ColumnRange>> tiers, int columnCount) {
    List<Issue> issues = new ArrayList<>();
    for (int tier = 1; tier < tiers.size(); tier++) {
      List<ColumnRange> uppers = tiers.get(tier - 1).stream().filter(range -> range.isValid(columnCount, 1)).toList();
      for (ColumnRange range : tiers.get(tier)) {
        if (!range.isValid(columnCount, 1)) {
          continue;
        }
        uppers.stream()
            .filter(upper -> upper.overlaps(range) && !upper.contains(range))
            .findFirst()
            .ifPresent(
                crossed ->
                    issues.add(
                        overlap(
                            range,
                            range.text() + "の見出しが、上の段の " + crossed.text() + "の見出しの境をまたいでいます。上の段の見出しの範囲に収めてください")));
      }
    }
    return issues;
  }

  private static Issue invalidRange(ColumnRange range, int columnCount, int minColumns) {
    String rule = minColumns == 1 ? "fromColumn は toColumn 以下に" : "結合する範囲は2列以上（fromColumn は toColumn より前）に";
    return Issue.error(
        "layout.invalid_column_range",
        range.path(),
        "列の範囲 " + range.from() + "〜" + range.to() + " が正しくありません。" + rule + "、toColumn は列の数（" + columnCount + "）以下にしてください");
  }

  private static Issue overlap(ColumnRange range, String message) {
    return Issue.error("layout.column_range_overlap", range.path(), message);
  }
}
