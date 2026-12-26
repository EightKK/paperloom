package dev.paperloom.pdf;

import dev.paperloom.pdf.draw.MissingGlyphs;
import dev.paperloom.pdf.validation.Issue;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 1つの PDF を描く間に見つけた問題を集め、利用側の関数（{@link RenderOptions#renderIssueListener()}）に渡す。
 *
 * <p>同じ帳票の同じ件の、同じ部品（path）の同じ問題（code）は1件にまとめる。複写式の部、固定行数の帳票の各ページ、
 * flow でページの境をまたいで続きを描く部品は、同じ部品を何度も描くため。件が違えば別にする（どの件を直せばよいかを
 * 一度に知らせるため。印字データの検証も件ごとに知らせる）。描けない文字（render.missing_glyph）は、文字が違えば別にする。
 * 表の行ごとに違う文字が欠けても、直す文字をすべて示すため。
 */
final class RenderIssues {

  private record Key(int jobIndex, int recordIndex, String code, String path, String detail) {}

  private final Consumer<RenderIssue> listener;
  private final int recordOffset;
  private final Set<Key> seen = new HashSet<>();
  private final List<RenderIssue> found = new ArrayList<>();

  /**
   * @param listener 見つけるたびに呼ぶ関数
   * @param recordOffset 描く印字データの最初の件が、利用側が渡した一覧の何件目か（renderEach で分けた PDF の最初の件）
   */
  RenderIssues(Consumer<RenderIssue> listener, int recordOffset) {
    this.listener = listener;
    this.recordOffset = recordOffset;
  }

  /**
   * @param recordIndex 描いている印字データの、描く一覧の中での位置（0 から）
   * @param pageNumber PDF の何ページ目か（1 から）
   */
  void report(Issue issue, int jobIndex, int recordIndex, int pageNumber) {
    int index = recordOffset + recordIndex;
    if (!seen.add(new Key(jobIndex, index, issue.code(), issue.path(), detailOf(issue)))) {
      return;
    }
    RenderIssue renderIssue = new RenderIssue(issue, jobIndex, index, pageNumber);
    found.add(renderIssue);
    listener.accept(renderIssue);
  }

  private static String detailOf(Issue issue) {
    return MissingGlyphs.CODE.equals(issue.code()) ? issue.message() : "";
  }

  /** 描く印字データの最初の件が、利用側が渡した一覧の何件目か（0 から）。 */
  int recordOffset() {
    return recordOffset;
  }

  /** 見つけた順のすべての問題。 */
  List<RenderIssue> all() {
    return List.copyOf(found);
  }

  /** strict で描いたとき、描けない部品（エラー）があれば、PDF を書き出す前に止める。 */
  void throwIfStrict(RenderOptions options) {
    if (options.strict() && found.stream().anyMatch(RenderIssue::isError)) {
      throw new RenderException(found);
    }
  }
}
