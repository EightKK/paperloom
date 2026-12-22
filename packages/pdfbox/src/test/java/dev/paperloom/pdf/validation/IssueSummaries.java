package dev.paperloom.pdf.validation;

import java.util.ArrayList;
import java.util.List;

/** 検証結果を、test/parity の期待値（「コード 場所 文」）と比べる文字列にする（core の parity.test.ts と同じ比べ方）。 */
public final class IssueSummaries {

  private IssueSummaries() {}

  /** 期待値に文がなければ（「コード 場所」だけなら）文を除く。期待値がない、余分な問題は文も載せる。 */
  public static List<Object> forExpected(List<Issue> issues, List<Object> expected) {
    List<Object> summaries = new ArrayList<>();
    for (int index = 0; index < issues.size(); index++) {
      Issue issue = issues.get(index);
      String place = issue.code() + " " + issue.path();
      boolean withMessage = index >= expected.size() || expected.get(index).toString().split(" ").length > 2;
      summaries.add(withMessage ? place + " " + issue.message() : place);
    }
    return summaries;
  }
}
