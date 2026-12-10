package dev.paperloom.print.ipp;

import java.util.List;
import java.util.Optional;

/**
 * IPP の要求か応答の1つ（文書を除く部分）。
 *
 * @param version 版（上位の1バイトが major、下位の1バイトが minor。{@link #VERSION_2_0} など）
 * @param code 要求では操作の番号（{@link IppOperation}）、応答では状態の番号（{@link IppStatus}）
 * @param requestId 要求の番号。応答には要求と同じ番号が入る
 * @param groups 属性のグループ。並んだ順のまま
 */
public record IppMessage(int version, int code, int requestId, List<IppGroup> groups) {

  /** IPP 2.0。IPP Everywhere のプリンタはこれに対応する。 */
  public static final int VERSION_2_0 = 0x0200;

  /** IPP 1.1。2.0 に対応しない古いプリンタのために使う。 */
  public static final int VERSION_1_1 = 0x0101;

  /** 版・番号を書く欄の上限（2バイト）。 */
  private static final int MAX_SHORT = 0xFFFF;

  public IppMessage {
    if (version < 0 || version > MAX_SHORT || code < 0 || code > MAX_SHORT) {
      throw new IllegalArgumentException("IPP の版か番号が 2 バイトに収まりません");
    }
    groups = List.copyOf(groups);
  }

  /** そのタグのグループ（同じタグのグループが複数あれば、すべて）の中で、最初に見つかった名前の属性。 */
  public Optional<IppAttribute> attribute(int groupTag, String name) {
    return groups.stream()
        .filter(group -> group.tag() == groupTag)
        .flatMap(group -> group.attribute(name).stream())
        .findFirst();
  }

  /** そのタグのグループに入っている属性の名前を、すべて。 */
  public List<String> names(int groupTag) {
    return groups.stream().filter(group -> group.tag() == groupTag).flatMap(group -> group.names().stream()).toList();
  }
}
