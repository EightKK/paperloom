package dev.paperloom.pdf.validation;

import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.definition.ResolvedOverride;
import dev.paperloom.pdf.definition.ResolvedPart;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * 共通部品の中の問題のときの、直すファイルとその中の場所。問題の場所（path）は、共通部品を組み込んだ後の帳票定義の中を
 * 指すので、そのままでは、帳票定義のファイルを開いても該当する行がない（core の validation/parts/part-sources.ts と同じ）。
 *
 * @param file 共通部品のファイル。帳票定義のファイルからの相対パス
 * @param path 共通部品のファイルの中の場所（JSON Pointer）
 */
public record IssueSource(String file, String path) {

  /** 使う場所に書く項目。この項目の問題は、共通部品のファイルではなく使う側を直す。 */
  public static final Set<String> KEYS_OF_USE =
      Set.of("id", "description", "when", "xMm", "yMm", "widthMm", "heightMm", "weight");

  /** 大きさを変えると、中の部品がはみ出すことがある属性。 */
  private static final Set<String> SIZE_ATTRIBUTES = Set.of("widthMm", "heightMm");

  /**
   * 共通部品の中の問題に、直すファイルと場所を添える。派生定義で変えた部品の問題には添えない。直すのは派生定義の overrides で、
   * 共通部品を直すとほかの帳票も変わってしまう。
   */
  public static List<Issue> addTo(List<Issue> issues, FormDefinition definition) {
    return definition.parts().isEmpty() ? issues : issues.stream().map(issue -> addTo(issue, definition)).toList();
  }

  public static Issue addTo(Issue issue, FormDefinition definition) {
    List<ResolvedPart> parts = definition.parts();
    if (issue.source() != null || isCausedByOverride(issue.path(), definition.overrides())) {
      return issue;
    }
    // 共通部品の中の共通部品が先に見つかるように、深い場所から選ぶ。
    return parts.stream()
        .filter(part -> isInside(issue.path(), part.path()))
        .max(Comparator.comparingInt(part -> part.path().length()))
        .map(part -> issue.withSource(new IssueSource(part.file(), "/body" + issue.path().substring(part.path().length()))))
        .orElse(issue);
  }

  /** 派生定義で変えた部品か、大きさを変えた部品の中の部品の問題か。 */
  private static boolean isCausedByOverride(String path, List<ResolvedOverride> overrides) {
    return overrides.stream()
        .filter(override -> (path + "/").startsWith(override.path() + "/"))
        .anyMatch(
            override ->
                !path.startsWith(override.path() + "/children/") || SIZE_ATTRIBUTES.contains(override.attribute()));
  }

  private static boolean isInside(String path, String partPath) {
    if (!path.startsWith(partPath + "/")) {
      return false;
    }
    String firstKey = path.substring(partPath.length() + 1).split("/", 2)[0];
    return !KEYS_OF_USE.contains(firstKey);
  }
}
