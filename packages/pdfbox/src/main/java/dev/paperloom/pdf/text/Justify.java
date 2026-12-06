package dev.paperloom.pdf.text;

import java.util.List;

/**
 * 均等割付（align: distribute）。
 * 漢字・かなの前後と空白の後ろに、余った幅を等しく分けて足す。
 */
final class Justify {

  private Justify() {}

  /**
   * 文字ごとの、後ろに足す間隔（px）。足せる場所がない、または余りがないときは全部 0。
   *
   * @param freePx 枠の幅から行の幅を引いた余り
   */
  static double[] gaps(ShapedText line, double freePx) {
    List<ShapedText.Glyph> glyphs = line.glyphs();
    double[] gaps = new double[glyphs.size()];
    if (freePx <= 0 || glyphs.size() < 2) {
      return gaps;
    }
    int last = lastVisibleIndex(glyphs);
    int count = 0;
    for (int index = 0; index < last; index++) {
      if (isOpportunity(glyphs, index)) {
        count++;
      }
    }
    if (count == 0) {
      return gaps;
    }
    double each = freePx / count;
    for (int index = 0; index < last; index++) {
      if (isOpportunity(glyphs, index)) {
        gaps[index] = each;
      }
    }
    return gaps;
  }

  /**
   * index の文字の後ろに間隔を足せるか。書式の文字（異体字セレクタなど、幅 0）は前の文字と一体として扱い、
   * その前後では分けない（「葛」と異体字セレクタの間に間隔を足さない）。
   */
  private static boolean isOpportunity(List<ShapedText.Glyph> glyphs, int index) {
    ShapedText.Glyph next = glyphs.get(index + 1);
    if (next.isInvisible()) {
      return false;
    }
    int current = index;
    while (current > 0 && glyphs.get(current).isInvisible()) {
      current--;
    }
    return isOpportunity(glyphs.get(current), next);
  }

  private static int lastVisibleIndex(List<ShapedText.Glyph> glyphs) {
    int last = glyphs.size() - 1;
    while (last > 0 && glyphs.get(last).isSpace()) {
      last--;
    }
    return last;
  }

  private static boolean isOpportunity(ShapedText.Glyph current, ShapedText.Glyph next) {
    return current.isSpace() || isCjk(current.codePoint()) || isCjk(next.codePoint());
  }

  /** 漢字・かな・全角の記号。 */
  static boolean isCjk(int codePoint) {
    Character.UnicodeScript script = Character.UnicodeScript.of(codePoint);
    if (script == Character.UnicodeScript.HAN
        || script == Character.UnicodeScript.HIRAGANA
        || script == Character.UnicodeScript.KATAKANA) {
      return true;
    }
    Character.UnicodeBlock block = Character.UnicodeBlock.of(codePoint);
    return block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION
        || block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS
        || block == Character.UnicodeBlock.ENCLOSED_CJK_LETTERS_AND_MONTHS;
  }
}
