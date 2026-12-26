package dev.paperloom.pdf.values;

import dev.paperloom.pdf.json.JsonObject;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 表（table）の行を、グループ（group）に分け、行ごとの改ページの決まり（rowBreaks）を付ける。core の
 * values/table-row-plan.ts と同じ規則で、test/parity/table-row-plan.json で突き合わせる。
 */
public final class TableRowPlan {

  /** 行の前の改ページ。PAGE は必ずする、AVOID は1ページに入る限りしない、AUTO は決まりがない。 */
  public enum BreakBefore { AUTO, PAGE, AVOID }

  /** 行と前の行を同じページに置く指定。前の行の KEEP_WITH_NEXT と、この行の KEEP_WITH_PREVIOUS。 */
  public enum KeepRule {
    KEEP_WITH_NEXT("keepWithNext"),
    KEEP_WITH_PREVIOUS("keepWithPrevious");

    private final String json;

    KeepRule(String json) {
      this.json = json;
    }

    /** JSON に書く名前。 */
    public String json() {
      return json;
    }
  }

  /**
   * 1行。
   *
   * @param index 一覧の何行目か（0 から）
   */
  public record PlannedRow(int index, BreakBefore breakBefore, List<KeepRule> keepRules) {}

  /**
   * 行の集まり。group のない表では、すべての行で1つ。
   *
   * @param hasHeader グループの見出しを描くか。by の値が空の行の集まりでは false
   */
  public record Group(boolean hasHeader, List<PlannedRow> rows) {}

  /** rowBreaks の rule。 */
  private enum Rule { PAGE_BREAK_BEFORE, KEEP_WITH_PREVIOUS, KEEP_WITH_NEXT }

  private TableRowPlan() {}

  /** 行を並べ替えず、除きもせずに、グループに分ける。規則の理由は core の planTableRows を参照。 */
  public static List<Group> of(JsonObject table, List<Map<String, Object>> rows) {
    JsonObject group = table.has("group") ? table.object("group") : null;
    List<JsonObject> rowBreaks = table.has("rowBreaks") ? table.objects("rowBreaks") : List.of();
    List<Group> groups = new ArrayList<>();
    String currentKey = null;
    Set<Rule> previous = Set.of();
    for (int index = 0; index < rows.size(); index++) {
      Set<Rule> rules = rulesOf(rowBreaks, rows.get(index));
      String key = group == null ? "" : keyOf(ValueResolver.rowValue(rows.get(index), group.string("by")));
      boolean joined = key.isEmpty() && rules.contains(Rule.KEEP_WITH_PREVIOUS) && !rules.contains(Rule.PAGE_BREAK_BEFORE);
      if (currentKey != null && (currentKey.equals(key) || joined)) {
        groups.getLast().rows().add(plannedRow(index, rules, previous));
      } else {
        // 表の最初の行の前では改ページしない（列の見出しだけのページができるため）。
        boolean groupBreak = group != null && group.bool("pageBreak", false);
        boolean forced = index > 0 && (groupBreak || rules.contains(Rule.PAGE_BREAK_BEFORE));
        List<PlannedRow> planned = new ArrayList<>();
        planned.add(new PlannedRow(index, forced ? BreakBefore.PAGE : BreakBefore.AUTO, List.of()));
        groups.add(new Group(!key.isEmpty(), planned));
        currentKey = key;
      }
      previous = rules;
    }
    return groups;
  }

  /** 必ず改ページする指定は、同じページに置く指定より優先する。 */
  private static PlannedRow plannedRow(int index, Set<Rule> rules, Set<Rule> previous) {
    List<KeepRule> keepRules = new ArrayList<>();
    if (previous.contains(Rule.KEEP_WITH_NEXT)) {
      keepRules.add(KeepRule.KEEP_WITH_NEXT);
    }
    if (rules.contains(Rule.KEEP_WITH_PREVIOUS)) {
      keepRules.add(KeepRule.KEEP_WITH_PREVIOUS);
    }
    BreakBefore kept = keepRules.isEmpty() ? BreakBefore.AUTO : BreakBefore.AVOID;
    return new PlannedRow(index, rules.contains(Rule.PAGE_BREAK_BEFORE) ? BreakBefore.PAGE : kept, keepRules);
  }

  private static Set<Rule> rulesOf(List<JsonObject> rowBreaks, Map<String, Object> row) {
    Set<Rule> rules = EnumSet.noneOf(Rule.class);
    for (JsonObject rowBreak : rowBreaks) {
      if (Conditions.evaluateRow(rowBreak.object("when"), row)) {
        rules.add(
            switch (rowBreak.string("rule")) {
              case "pageBreakBefore" -> Rule.PAGE_BREAK_BEFORE;
              case "keepWithPrevious" -> Rule.KEEP_WITH_PREVIOUS;
              default -> Rule.KEEP_WITH_NEXT;
            });
      }
    }
    return rules;
  }

  /** 条件の equals と同じく文字として比べる（1 と "1" は同じグループ）。空は ""。 */
  private static String keyOf(Object value) {
    return ScalarValues.isEmpty(value) ? "" : ScalarValues.toJsString(value);
  }
}
