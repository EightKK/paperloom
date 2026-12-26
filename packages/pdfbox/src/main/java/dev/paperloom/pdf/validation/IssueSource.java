package dev.paperloom.pdf.validation;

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

  /** 共通部品の中の問題に、直すファイルと場所を添える。 */
  public static List<Issue> addTo(List<Issue> issues, List<ResolvedPart> parts) {
    return parts.isEmpty() ? issues : issues.stream().map(issue -> addTo(issue, parts)).toList();
  }

  public static Issue addTo(Issue issue, List<ResolvedPart> parts) {
    if (issue.source() != null) {
      return issue;
    }
    // 共通部品の中の共通部品が先に見つかるように、深い場所から選ぶ。
    return parts.stream()
        .filter(part -> isInside(issue.path(), part.path()))
        .max(Comparator.comparingInt(part -> part.path().length()))
        .map(part -> issue.withSource(new IssueSource(part.file(), "/body" + issue.path().substring(part.path().length()))))
        .orElse(issue);
  }

  private static boolean isInside(String path, String partPath) {
    if (!path.startsWith(partPath + "/")) {
      return false;
    }
    String firstKey = path.substring(partPath.length() + 1).split("/", 2)[0];
    return !KEYS_OF_USE.contains(firstKey);
  }
}
