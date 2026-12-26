package dev.paperloom.pdf;

import java.util.List;
import java.util.stream.Collectors;

/**
 * strict（{@link RenderOptions.Builder#strict}）で描いたときに、描けない部品や文字があったので PDF を作らなかった。
 * issues に、描くときに見つけたすべての問題（警告を含む）を持つ。
 */
public final class RenderException extends RuntimeException {

  private static final long serialVersionUID = 1L;
  private final transient List<RenderIssue> issues;

  public RenderException(List<RenderIssue> issues) {
    super(
        "描けない部品か文字があるので PDF を作りません（エラー "
            + issues.stream().filter(RenderIssue::isError).count()
            + " 件）\n"
            + issues.stream().map(RenderIssue::toString).collect(Collectors.joining("\n")));
    this.issues = List.copyOf(issues);
  }

  public List<RenderIssue> issues() {
    return issues;
  }
}
