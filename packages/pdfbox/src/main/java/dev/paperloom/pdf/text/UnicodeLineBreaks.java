package dev.paperloom.pdf.text;

import static dev.paperloom.pdf.text.LineBreakClass.AL;
import static dev.paperloom.pdf.text.LineBreakClass.B2;
import static dev.paperloom.pdf.text.LineBreakClass.BA;
import static dev.paperloom.pdf.text.LineBreakClass.BB;
import static dev.paperloom.pdf.text.LineBreakClass.CB;
import static dev.paperloom.pdf.text.LineBreakClass.CL;
import static dev.paperloom.pdf.text.LineBreakClass.CM;
import static dev.paperloom.pdf.text.LineBreakClass.CP;
import static dev.paperloom.pdf.text.LineBreakClass.EB;
import static dev.paperloom.pdf.text.LineBreakClass.EM;
import static dev.paperloom.pdf.text.LineBreakClass.EX;
import static dev.paperloom.pdf.text.LineBreakClass.GL;
import static dev.paperloom.pdf.text.LineBreakClass.H2;
import static dev.paperloom.pdf.text.LineBreakClass.H3;
import static dev.paperloom.pdf.text.LineBreakClass.HY;
import static dev.paperloom.pdf.text.LineBreakClass.ID;
import static dev.paperloom.pdf.text.LineBreakClass.IN;
import static dev.paperloom.pdf.text.LineBreakClass.IS;
import static dev.paperloom.pdf.text.LineBreakClass.JL;
import static dev.paperloom.pdf.text.LineBreakClass.JT;
import static dev.paperloom.pdf.text.LineBreakClass.JV;
import static dev.paperloom.pdf.text.LineBreakClass.NS;
import static dev.paperloom.pdf.text.LineBreakClass.NU;
import static dev.paperloom.pdf.text.LineBreakClass.OP;
import static dev.paperloom.pdf.text.LineBreakClass.PO;
import static dev.paperloom.pdf.text.LineBreakClass.PR;
import static dev.paperloom.pdf.text.LineBreakClass.QU;
import static dev.paperloom.pdf.text.LineBreakClass.RI;
import static dev.paperloom.pdf.text.LineBreakClass.SP;
import static dev.paperloom.pdf.text.LineBreakClass.SY;
import static dev.paperloom.pdf.text.LineBreakClass.WJ;
import static dev.paperloom.pdf.text.LineBreakClass.ZW;
import static dev.paperloom.pdf.text.LineBreakClass.ZWJ;

import java.util.EnumSet;
import java.util.Set;

/**
 * UAX #14（Unicode Line Breaking Algorithm）の規則 LB7〜LB31 で、折り返してよい位置を求める。
 * Chrome が使う ICU（lang="ja"・line-break: strict）と同じ結果になるように、Chrome で測って確かめた。
 *
 * <p>結合する文字（CM・ZWJ）は前の文字とまとめて1つの単位にし（LB9）、単位の間ごとに、規則を上から順に当てて
 * 最初に決まったものを使う。ヘブライ文字の規則（LB21a・LB21b）とブラーフミー系の文字の規則（LB28a）は、
 * 帳票で使わないので省く（ヘブライ文字は英字として扱う）。
 */
final class UnicodeLineBreaks {

  private static final int ZERO_WIDTH_JOINER = 0x200D;
  private static final int HYPHEN = 0x2010;
  private static final int EN_DASH = 0x2013;
  private static final int LATIN1_LAST = 0xFF;
  private static final Set<LineBreakClass> BEFORE_OPENING_QUOTE = EnumSet.of(OP, QU, GL, SP, ZW);
  private static final Set<LineBreakClass> AFTER_CLOSING_QUOTE = EnumSet.of(SP, GL, WJ, CL, QU, CP, EX, IS, SY, ZW);
  private static final Set<LineBreakClass> BEFORE_WORD_HYPHEN = EnumSet.of(SP, ZW, CB, GL);
  private static final Set<LineBreakClass> HANGUL = EnumSet.of(JL, JV, JT, H2, H3);

  private final int[] codePoints;
  /** 単位の先頭の文字の番号。 */
  private final int[] starts;
  /** 単位の種類（結合する文字をまとめた単位は、先頭の文字の種類）。 */
  private final LineBreakClass[] classes;
  private final int count;

  private UnicodeLineBreaks(int[] codePoints) {
    this.codePoints = codePoints;
    this.starts = new int[codePoints.length];
    this.classes = new LineBreakClass[codePoints.length];
    int units = 0;
    for (int index = 0; index < codePoints.length; index++) {
      LineBreakClass type = LineBreakClass.of(codePoints[index]);
      boolean combining = type == CM || type == ZWJ;
      // 結合する文字は前の文字とまとめる（LB9）。空白とゼロ幅スペースの後ろでは切り離す。
      if (combining && units > 0 && classes[units - 1] != SP && classes[units - 1] != ZW) {
        continue;
      }
      starts[units] = index;
      // 前に付く文字のない結合する文字は、英字と同じに扱う（LB10）。
      classes[units] = combining ? AL : type;
      units++;
    }
    this.count = units;
  }

  /**
   * 文字（コードポイント）の並びのうち、どの文字の前で折り返してよいか。
   *
   * @return 長さは文字の数。[i] が true なら、i 番目の文字の前で折り返してよい
   */
  static boolean[] of(int[] codePoints) {
    UnicodeLineBreaks rules = new UnicodeLineBreaks(codePoints);
    boolean[] result = new boolean[codePoints.length];
    for (int unit = 1; unit < rules.count; unit++) {
      result[rules.starts[unit]] = rules.breaksBefore(unit);
    }
    return result;
  }

  private boolean breaksBefore(int unit) {
    LineBreakClass before = classes[unit - 1];
    LineBreakClass after = classes[unit];
    Boolean decided = spaceAndGlueRules(unit, before, after);
    if (decided == null) {
      decided = punctuationRules(unit, before, after);
    }
    if (decided == null) {
      decided = quoteRules(unit, before, after);
    }
    if (decided == null) {
      decided = hyphenRules(unit, before, after);
    }
    if (decided == null) {
      decided = wordRules(unit, before, after);
    }
    // どの規則にも当たらなければ区切ってよい（LB31）。
    return decided == null || decided;
  }

  /** LB7〜LB12a：空白・ゼロ幅の文字・つなぎ。 */
  private Boolean spaceAndGlueRules(int unit, LineBreakClass before, LineBreakClass after) {
    if (after == SP || after == ZW) {
      return false;
    }
    if (classOrNull(lastNonSpace(unit)) == ZW) {
      return true;
    }
    if (codePointAt(starts[unit] - 1) == ZERO_WIDTH_JOINER) {
      return false;
    }
    if (after == WJ || before == WJ || before == GL) {
      return false;
    }
    if (after == GL && before != SP && before != BA && before != HY) {
      return false;
    }
    return null;
  }

  /** LB13〜LB18：閉じ括弧・句読点の前、開き括弧の後ろ、空白の後ろ。 */
  private Boolean punctuationRules(int unit, LineBreakClass before, LineBreakClass after) {
    if (after == CL || after == CP || after == EX || after == SY) {
      return false;
    }
    int previous = lastNonSpace(unit);
    LineBreakClass previousClass = classOrNull(previous);
    if (previousClass == OP) {
      return false;
    }
    if (previousClass == QU
        && isInitialQuote(previous)
        && (previous == 0 || BEFORE_OPENING_QUOTE.contains(classes[previous - 1]))) {
      return false;
    }
    if (after == QU && isFinalQuote(unit) && (unit + 1 == count || AFTER_CLOSING_QUOTE.contains(classes[unit + 1]))) {
      return false;
    }
    if (before == SP && after == IS && classOrNull(unit + 1) == NU) {
      return true;
    }
    if (after == IS
        || after == NS && (previousClass == CL || previousClass == CP)
        || after == B2 && previousClass == B2) {
      return false;
    }
    return before == SP ? Boolean.TRUE : null;
  }

  /** LB19・LB19a：引用符。開き・閉じの分からない引用符は、東アジアの文字に挟まれたときだけ区切る。 */
  private Boolean quoteRules(int unit, LineBreakClass before, LineBreakClass after) {
    if (after == QU && !isInitialQuote(unit) || before == QU && !isFinalQuote(unit - 1)) {
      return false;
    }
    if (after == QU && (!isEastAsianUnit(unit - 1) || unit + 1 == count || !isEastAsianUnit(unit + 1))) {
      return false;
    }
    if (before == QU && (!isEastAsianUnit(unit) || unit < 2 || !isEastAsianUnit(unit - 2))) {
      return false;
    }
    return null;
  }

  /** LB20〜LB22：置き換える文字・語の頭のハイフン・行頭に置かない文字・リーダ。 */
  private Boolean hyphenRules(int unit, LineBreakClass before, LineBreakClass after) {
    if (after == CB || before == CB) {
      return true;
    }
    // 語の頭のハイフン（- ‐ –）の後ろでは区切らない（LB20a。Unicode 16 から – も含む）。
    int hyphen = codePointOfUnit(unit - 1);
    boolean wordHyphen = before == HY || hyphen == HYPHEN || hyphen == EN_DASH;
    if (wordHyphen && after == AL && (unit < 2 || BEFORE_WORD_HYPHEN.contains(classes[unit - 2]))) {
      return false;
    }
    if (after == BA || after == HY || after == NS || after == IN || before == BB) {
      return false;
    }
    return null;
  }

  /** LB23〜LB30b：英数字・数・通貨記号・ハングル・括弧と語・地域指示記号・絵文字。 */
  private Boolean wordRules(int unit, LineBreakClass before, LineBreakClass after) {
    boolean ideographic = before == ID || before == EB || before == EM;
    if (before == AL && after == NU
        || before == NU && after == AL
        || before == PR && (after == ID || after == EB || after == EM)
        || ideographic && after == PO
        || (before == PR || before == PO) && after == AL
        || before == AL && (after == PR || after == PO)
        || isInNumber(unit, before, after)
        || isInHangulSyllable(before, after)
        || before == AL && after == AL
        || before == IS && after == AL
        || (before == AL || before == NU) && after == OP && !isEastAsianUnit(unit)
        || before == CP && !isEastAsianUnit(unit - 1) && (after == AL || after == NU)
        || before == EB && after == EM) {
      return false;
    }
    if (before == RI && after == RI) {
      // 国旗は地域指示記号2つで1つなので、2つずつの組の間でだけ区切る（LB30a）。
      int run = 0;
      for (int index = unit - 1; index >= 0 && classes[index] == RI; index--) {
        run++;
      }
      return run % 2 == 0;
    }
    return null;
  }

  /** LB25：数（符号・通貨記号・区切り・括弧を含む）の途中。 */
  private boolean isInNumber(int unit, LineBreakClass before, LineBreakClass after) {
    // Chrome は、境目の両側がどちらも Latin-1（U+00FF まで）の文字なら、前後の文脈を見る数の規則を当てない
    // （1.¥ や ¥(1 では区切り、1.€ や ¥（1 では区切らない。Chrome で測った結果）。
    boolean pairOnly = codePointAt(starts[unit] - 1) <= LATIN1_LAST && codePointOfUnit(unit) <= LATIN1_LAST;
    if (after == PO || after == PR) {
      if (before == NU) {
        return true;
      }
      int index = before == CL || before == CP ? unit - 2 : unit - 1;
      return !pairOnly && classOrNull(skipNumberSeparators(index)) == NU;
    }
    if (before == PO || before == PR) {
      if (after == NU) {
        return true;
      }
      LineBreakClass next = classOrNull(unit + 1);
      return after == OP && !pairOnly && (next == NU || next == IS && classOrNull(unit + 2) == NU);
    }
    return after == NU && (before == HY || before == IS || classOrNull(skipNumberSeparators(unit - 1)) == NU);
  }

  /** LB26・LB27：ハングルの字母でつづる音節の途中と、音節に付く通貨記号など。 */
  private static boolean isInHangulSyllable(LineBreakClass before, LineBreakClass after) {
    return before == JL && (after == JL || after == JV || after == H2 || after == H3)
        || (before == JV || before == H2) && (after == JV || after == JT)
        || (before == JT || before == H3) && after == JT
        || HANGUL.contains(before) && after == PO
        || before == PR && HANGUL.contains(after);
  }

  /** index から前に向かって、数の中の区切り（SY・IS）を飛ばした単位の番号。 */
  private int skipNumberSeparators(int index) {
    int current = index;
    while (current >= 0 && (classes[current] == SY || classes[current] == IS)) {
      current--;
    }
    return current;
  }

  /** unit の前の、空白でない単位の番号。なければ -1。 */
  private int lastNonSpace(int unit) {
    int index = unit - 1;
    while (index >= 0 && classes[index] == SP) {
      index--;
    }
    return index;
  }

  private LineBreakClass classOrNull(int unit) {
    return unit >= 0 && unit < count ? classes[unit] : null;
  }

  private int codePointOfUnit(int unit) {
    return unit >= 0 ? codePoints[starts[unit]] : -1;
  }

  private int codePointAt(int index) {
    return index >= 0 ? codePoints[index] : -1;
  }

  private boolean isInitialQuote(int unit) {
    return Character.getType(codePointOfUnit(unit)) == Character.INITIAL_QUOTE_PUNCTUATION;
  }

  private boolean isFinalQuote(int unit) {
    return Character.getType(codePointOfUnit(unit)) == Character.FINAL_QUOTE_PUNCTUATION;
  }

  /**
   * 単位の先頭の文字が東アジアの文字か。前に付く文字のない結合する文字（LB10 で英字として扱うもの）は、
   * 濁点（U+3099）のように幅が全角でも東アジアの文字としない（Chrome と同じ）。
   */
  private boolean isEastAsianUnit(int unit) {
    int codePoint = codePointOfUnit(unit);
    LineBreakClass own = LineBreakClass.of(codePoint);
    return own != CM && own != ZWJ && LineBreakClass.isEastAsian(codePoint);
  }
}
