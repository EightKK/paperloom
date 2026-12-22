package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.validation.Issue;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 部品の id が帳票の中で重ならないことを確かめる（core の validation/rules/duplicate-id-rule.ts と同じ規則）。
 * id は診断結果やレビューで部品を指す名前なので、重なると指す部品が決まらない。2つ目以降の部品を知らせる。
 */
public final class DuplicateIdRule {

  private DuplicateIdRule() {}

  public static List<Issue> check(List<ComponentVisit> visits) {
    List<Issue> issues = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (ComponentVisit visit : visits) {
      String id = visit.component().string("id", null);
      if (id != null && !seen.add(id)) {
        issues.add(Issue.error("reference.duplicate_id", visit.path() + "/id", "id「" + id + "」が重複しています"));
      }
    }
    return issues;
  }
}
