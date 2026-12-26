package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.validation.Issue;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * 読み込んだどの書体にもなく、描けなかった文字を知らせる（render.missing_glyph）。幅だけが空き、印刷物から文字が欠けるので
 * エラーにする（strict では PDF を作らない）。
 *
 * <p>印字データの検証の data.unsupported_character は、値の文字が部品の書体にないことの警告で、ほかの書体で描ける文字も
 * 含み、固定の文言や画像の中の文字は含まない。実際に欠けたかどうかは、描くときにしか分からない。
 */
public final class MissingGlyphs {

  public static final String CODE = "render.missing_glyph";
  /** 説明に並べる文字の数の上限。外国語の長い文などで、説明が長くなりすぎないようにする。 */
  private static final int MAX_REPORTED_CHARACTERS = 5;

  private MissingGlyphs() {}

  /**
   * @param path 文字を描いた部品の場所（{@link ComponentPaths}）
   * @param characters 描けなかった文字。なければ知らせない
   */
  public static void report(DrawContext context, String path, Collection<String> characters) {
    if (!characters.isEmpty()) {
      context.report(Issue.error(CODE, path, describe(List.copyOf(new LinkedHashSet<>(characters)))));
    }
  }

  private static String describe(List<String> characters) {
    String listed =
        characters.stream()
            .limit(MAX_REPORTED_CHARACTERS)
            .map(character -> String.format(Locale.ROOT, "「%s」（U+%04X）", character, character.codePointAt(0)))
            .collect(Collectors.joining());
    int rest = characters.size() - MAX_REPORTED_CHARACTERS;
    return "読み込んだどの書体にもない文字があり、描けません："
        + listed
        + (rest > 0 ? " ほか " + rest + " 文字" : "")
        + "。別の文字に置き換えるか、その文字のあるフォントをアプリで足してください（FontLibrary の withFallback）";
  }
}
