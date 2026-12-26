package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.values.TableRowPlan;
import dev.paperloom.pdf.values.TableRowPlan.BreakBefore;
import dev.paperloom.pdf.values.TableRowPlan.Group;
import dev.paperloom.pdf.values.TableRowPlan.KeepRule;
import dev.paperloom.pdf.values.TableRowPlan.PlannedRow;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 流し込み型の表（{@link FlowTable}）の、行ごとのグループと改ページの決まり（{@link TableRowPlan}）。行の番号で引く。
 * group も rowBreaks もない表では、すべての行が見出しのない1つの集まりで、どの行の間でも改ページしてよい。
 */
final class FlowTableGroups {

  /** group の keepTogether を守れなかったことを、描画の記録に書く名前。 */
  private static final String KEEP_TOGETHER = "keepTogether";

  /**
   * @param group 行の入っている集まり
   * @param plan この行の改ページの決まり
   */
  private record Member(Group group, PlannedRow plan) {}

  private final boolean keepTogether;
  private final List<Member> members = new ArrayList<>();

  FlowTableGroups(JsonObject table, List<Map<String, Object>> rows) {
    this.keepTogether = table.has("group") && table.object("group").bool(KEEP_TOGETHER, false);
    for (Group group : TableRowPlan.of(table, rows)) {
      for (PlannedRow plan : group.rows()) {
        members.add(new Member(group, plan));
      }
    }
  }

  /** 集まりの最初の行か。 */
  boolean isFirst(int index) {
    return firstOf(index) == index;
  }

  /** 行の入っている集まりの、最初の行の番号。 */
  int firstOf(int index) {
    return members.get(index).group().rows().getFirst().index();
  }

  /** 集まりの最後の行か。 */
  boolean isLast(int index) {
    return members.get(index).group().rows().getLast().index() == index;
  }

  boolean hasHeader(int index) {
    return members.get(index).group().hasHeader();
  }

  /** この行の前で、必ず改ページするか。 */
  boolean isForced(int index) {
    return members.get(index).plan().breakBefore() == BreakBefore.PAGE;
  }

  /** この行と前の行を同じページに置く指定があるか（グループを1ページにまとめる指定は含まない）。 */
  boolean isKeptWithPrevious(int index) {
    return !members.get(index).plan().keepRules().isEmpty();
  }

  /** この行の前で改ページすると、守れなくなる指定（描画の記録に書く名前）。なければ、改ページしてよい場所。 */
  List<String> relaxedBefore(int index) {
    List<String> relaxed = new ArrayList<>();
    if (keepTogether && hasHeader(index) && !isFirst(index)) {
      relaxed.add(KEEP_TOGETHER);
    }
    members.get(index).plan().keepRules().stream().map(KeepRule::json).forEach(relaxed::add);
    return relaxed;
  }
}
