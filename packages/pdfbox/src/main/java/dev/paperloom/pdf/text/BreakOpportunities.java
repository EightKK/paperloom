package dev.paperloom.pdf.text;

/**
 * 折り返してよい位置を、Vue の描画（Chrome）と同じ規則で求める。
 *
 * <p>Vue の描画は、lang="ja" の文書で white-space: pre-wrap・line-break: strict の CSS を使う。Chrome（Blink）は
 * 折り返してよい位置を次の順に決めるので、同じ順で確かめる（Chrome 158 で測って確かめた）。
 *
 * <ol>
 *   <li>空白（U+0020・タブ）：空白の並びの中と前では区切らず、並びの後ろで必ず区切る
 *   <li>隣り合う2文字がどちらも ASCII：Blink 独自の表（{@link #ASCII_BREAKS}）で決める
 *   <li>それ以外：ICU の規則（UAX #14。{@link UnicodeLineBreaks}）で決める
 *   <li>区切る位置に続く全角空白（U+3000）は行末にぶら下げるので、全角空白の後ろで区切る
 * </ol>
 *
 * <p>JDK の BreakIterator は規則が古く、「・」「…」の前や「TEL:03」の : の後ろで区切ってしまうため使わない。
 */
final class BreakOpportunities {

  /**
   * Blink が ASCII の2文字の間で区切る組（Chrome で測った）。{前の文字の並び, 後ろに来たら区切る文字の並び}。
   * ここにない ASCII の組は区切らない（英字・数字の間、「/」「:」「.」の後ろ、「(」の前の英数字など）。
   * 「-」の後ろの数字は、文脈で決める（{@link #breaksBetweenAscii}）。
   */
  private static final String[][] ASCII_BREAKS = {
    // 閉じ括弧・句読点などの後ろは、開き括弧の前でだけ区切る。
    {"!\"#%&)*+,.:;=>\\]|}~", "(<[{"},
    // 「-」の後ろは、多くの文字の前で区切る（ABCD-EFGH のような長い語を区切れるように）。
    {"-", "\"#%&'(*+-<=>@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\^_`abcdefghijklmnopqrstuvwxyz{|~"},
    // 「?」の後ろも区切る（URL の ? の後ろなど）。
    {"?", "#$%&(*+-0123456789<=>@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\^_`abcdefghijklmnopqrstuvwxyz{|~"},
  };
  private static final int ASCII_FIRST = '!';
  private static final int ASCII_LAST = '~';
  private static final int ASCII_END = 0x80;
  private static final boolean[][] ASCII_TABLE = asciiTable();
  private static final int IDEOGRAPHIC_SPACE = 0x3000;

  private BreakOpportunities() {}

  /**
   * 文字（コードポイント）の並びのうち、どの文字の前で折り返してよいか。
   *
   * @return 長さは文字の数。[i] が true なら、i 番目の文字の前で折り返してよい（[0] は常に false）
   */
  static boolean[] of(int[] codePoints) {
    boolean[] unicode = UnicodeLineBreaks.of(codePoints);
    boolean[] result = new boolean[codePoints.length];
    for (int index = 1; index < codePoints.length; index++) {
      int before = codePoints[index - 1];
      int after = codePoints[index];
      if (isBreakableSpace(after)) {
        continue;
      }
      if (isBreakableSpace(before)) {
        result[index] = true;
      } else if (before < ASCII_END && after < ASCII_END) {
        result[index] = breaksBetweenAscii(index >= 2 ? codePoints[index - 2] : 0, before, after);
      } else {
        result[index] = unicode[index];
      }
    }
    hangIdeographicSpaces(codePoints, result);
    return result;
  }

  /** Blink が空白として扱う文字（U+3000 などは含まない）。 */
  private static boolean isBreakableSpace(int codePoint) {
    return codePoint == ' ' || codePoint == '\t';
  }

  private static boolean breaksBetweenAscii(int beforePrevious, int before, int after) {
    // 「-」の後ろの数字は、- の前が英数字のときだけ区切る（ABCD-1234 は区切り、-1234 の負の符号は区切らない）。
    if (before == '-' && isAsciiDigit(after)) {
      return isAsciiDigit(beforePrevious) || isAsciiLetter(beforePrevious);
    }
    if (before < ASCII_FIRST || before > ASCII_LAST || after < ASCII_FIRST || after > ASCII_LAST) {
      return false;
    }
    return ASCII_TABLE[before - ASCII_FIRST][after - ASCII_FIRST];
  }

  private static boolean isAsciiDigit(int codePoint) {
    return codePoint >= '0' && codePoint <= '9';
  }

  private static boolean isAsciiLetter(int codePoint) {
    return codePoint >= 'A' && codePoint <= 'Z' || codePoint >= 'a' && codePoint <= 'z';
  }

  private static boolean[][] asciiTable() {
    int size = ASCII_LAST - ASCII_FIRST + 1;
    boolean[][] table = new boolean[size][size];
    for (String[] rule : ASCII_BREAKS) {
      for (char before : rule[0].toCharArray()) {
        for (char after : rule[1].toCharArray()) {
          table[before - ASCII_FIRST][after - ASCII_FIRST] = true;
        }
      }
    }
    return table;
  }

  /**
   * 全角空白（U+3000）の前で区切れるときは、全角空白（と続く空白）の後ろで区切る。Chrome は区切った位置に続く
   * 全角空白を行末にぶら下げ、次の行の頭に置かないため。後ろが閉じ括弧（」、など）でも区切る。
   */
  private static void hangIdeographicSpaces(int[] codePoints, boolean[] breaks) {
    for (int index = 1; index < codePoints.length; index++) {
      if (!breaks[index] || codePoints[index] != IDEOGRAPHIC_SPACE) {
        continue;
      }
      int end = index;
      while (end < codePoints.length && (codePoints[end] == IDEOGRAPHIC_SPACE || isBreakableSpace(codePoints[end]))) {
        breaks[end] = false;
        end++;
      }
      if (end < codePoints.length) {
        breaks[end] = true;
      }
      index = end;
    }
  }
}
