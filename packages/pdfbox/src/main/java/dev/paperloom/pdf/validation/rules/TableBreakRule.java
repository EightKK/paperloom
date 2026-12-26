package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import java.util.ArrayList;
import java.util.List;

/**
 * 表の改ページの指定（group の keepTogether・pageBreak と、rowBreaks）が、効く場所に書いてあるかを確かめる
 * （core の validation/rules/table-break-rule.ts と同じ規則・同じ順）。途中で改ページできるのは、flow の帳票の body から、
 * 高さを決めない stack だけをたどった先の表だけ。
 */
public final class TableBreakRule {

  private TableBreakRule() {}

  public static List<Issue> check(JsonObject definition, List<ComponentVisit> visits) {
    boolean isFlow = "flow".equals(definition.object("pagination").string("mode"));
    List<String> flowing = new ArrayList<>();
    List<Issue> issues = new ArrayList<>();
    for (ComponentVisit visit : visits) {
      boolean flows = isFlow && isFlowing(visit, flowing);
      if (flows && "stack".equals(visit.type())) {
        flowing.add(visit.path());
      }
      if ("table".equals(visit.type()) && !flows) {
        issues.addAll(unavailable(visit.component(), visit.path()));
      }
    }
    return issues;
  }

  /** 途中で改ページできる stack と、その中の表か。親から順にたどるので、親の判定は済んでいる。 */
  private static boolean isFlowing(ComponentVisit visit, List<String> flowing) {
    // body の stack は、heightMm があっても中を流し込む。
    if (visit.parent() == null) {
      return "stack".equals(visit.type());
    }
    String parentPath = visit.path().substring(0, visit.path().lastIndexOf("/children/"));
    boolean flows = "table".equals(visit.type()) || ("stack".equals(visit.type()) && !visit.component().has("heightMm"));
    return flows && flowing.contains(parentPath);
  }

  private static List<Issue> unavailable(JsonObject table, String path) {
    List<String> names = new ArrayList<>();
    JsonObject group = table.has("group") ? table.object("group") : JsonObject.empty();
    if (group.bool("keepTogether", false)) {
      names.add("group/keepTogether");
    }
    if (group.bool("pageBreak", false)) {
      names.add("group/pageBreak");
    }
    if (table.has("rowBreaks")) {
      names.add("rowBreaks");
    }
    return names.stream()
        .map(
            name ->
                Issue.error(
                    "layout.page_break_not_available",
                    path + "/" + name,
                    "改ページの指定は、flow の帳票の body か、その中の高さを決めない stack に直接置いた表でだけ使えます"))
        .toList();
  }
}
