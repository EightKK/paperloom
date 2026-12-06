package dev.paperloom.pdf.validation;

import java.util.List;
import java.util.stream.Collectors;

/** 帳票定義か印字データにエラーがあり、描けないとき。issues にすべての問題を持つ。 */
public final class ValidationException extends RuntimeException {

  private static final long serialVersionUID = 1L;
  private final transient List<Issue> issues;

  public ValidationException(String subject, List<Issue> issues) {
    super(
        subject
            + "にエラーがあります（"
            + issues.stream().filter(Issue::isError).count()
            + " 件）\n"
            + issues.stream().map(Issue::toString).collect(Collectors.joining("\n")));
    this.issues = List.copyOf(issues);
  }

  public List<Issue> issues() {
    return issues;
  }
}
