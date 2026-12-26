package dev.paperloom.pdf.text;

import java.util.ArrayList;
import java.util.List;

/**
 * 文字を、描く書体と送り幅の並びにしたもの。幅は px。
 */
public final class ShapedText {

  /**
   * 1文字。
   *
   * @param text 文字（サロゲートペアは2つの char）
   * @param face 描く書体（書体にない文字は代わりのフォント）
   * @param advancePx 送り幅（px。文字の間隔を含む）
   */
  public record Glyph(String text, int codePoint, FontFace face, double advancePx) {

    public boolean isSpace() {
      return codePoint == ' ' || codePoint == '　';
    }

    /** 何も描かない書式の文字（幅 0）。 */
    public boolean isInvisible() {
      return InvisibleCharacters.contains(codePoint);
    }

    /**
     * 描く文字か。どの書体にもない文字は描かない（幅だけ空ける）。書式の文字（ソフトハイフン・ゼロ幅スペース・
     * 異体字セレクタなど）は、書体に字形があっても描かない。ブラウザは描かないので、書体のソフトハイフンの字形や
     * .notdef の四角を描くと見た目が違ってしまう。
     */
    public boolean isDrawable() {
      return !isInvisible() && face.hasGlyph(codePoint);
    }

    /**
     * どの書体にもないために、見えるはずの文字が欠けるか。空白と書式の文字は、字形がなくても見た目が変わらない。
     * DEL（U+007F）は、印字データの検証（data.unsupported_character）と同じく数えない。
     */
    boolean isMissing() {
      boolean blank = Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
      return !blank && codePoint != 0x7f && !isInvisible() && !face.hasGlyph(codePoint);
    }
  }

  private final List<Glyph> glyphs;

  ShapedText(List<Glyph> glyphs) {
    this.glyphs = List.copyOf(glyphs);
  }

  /** 文字の並びを、書体ごとの送り幅で測る。書体にない文字は代わりのフォントで測る。 */
  public static ShapedText shape(String text, TextStyle style, FontSession fonts) {
    FontFace primary = fonts.face(style.fontKey(), style.bold());
    double sizePx = style.sizePx();
    double spacingPx = style.letterSpacingEm() * sizePx;
    List<Glyph> glyphs = new ArrayList<>();
    text.codePoints()
        .filter(codePoint -> codePoint >= ' ' || codePoint == '\t')
        .forEach(
            codePoint -> {
              if (InvisibleCharacters.contains(codePoint)) {
                glyphs.add(invisible(codePoint, primary));
                return;
              }
              FontFace face = faceFor(codePoint, primary, fonts, style);
              double advance = face.advanceEm(codePoint) * sizePx + spacingPx;
              glyphs.add(new Glyph(Character.toString(codePoint), codePoint, face, advance));
            });
    return new ShapedText(glyphs);
  }

  /**
   * 書式の文字は、幅も文字の間隔もない字として残す（ブラウザと同じ）。並びから除かないのは、改行できる位置
   * （ゼロ幅スペースの後など）を LineBreaker が文字から決めるため。書体は代わりのフォントを探さず本体の書体にして、
   * 行の高さを変えないようにする。
   */
  private static Glyph invisible(int codePoint, FontFace primary) {
    return new Glyph(Character.toString(codePoint), codePoint, primary, 0);
  }

  /**
   * 縦書きの文字の並びを、縦の送りで測る。立てる文字は縦書き用の書体（isVertical）にし、
   * 横に倒す文字（英数字など）は横書きの書体のまま、横の送り幅を縦の送りにする。
   *
   * @param allUpright すべての文字を立てるか（text-orientation: upright）
   */
  public static ShapedText shapeVertical(
      String text, TextStyle style, FontSession fonts, boolean allUpright) {
    FontFace primary = fonts.face(style.fontKey(), style.bold());
    double sizePx = style.sizePx();
    double spacingPx = style.letterSpacingEm() * sizePx;
    List<Glyph> glyphs = new ArrayList<>();
    text.codePoints()
        .filter(codePoint -> codePoint >= ' ' || codePoint == '\t')
        .forEach(
            codePoint -> {
              if (InvisibleCharacters.contains(codePoint)) {
                glyphs.add(invisible(codePoint, primary));
                return;
              }
              FontFace face = faceFor(codePoint, primary, fonts, style);
              if (allUpright || VerticalOrientation.isUpright(codePoint)) {
                FontFace upright = fonts.verticalOf(face);
                double advance = upright.verticalAdvanceEm(codePoint) * sizePx + spacingPx;
                glyphs.add(new Glyph(Character.toString(codePoint), codePoint, upright, advance));
              } else {
                double advance = face.advanceEm(codePoint) * sizePx + spacingPx;
                glyphs.add(new Glyph(Character.toString(codePoint), codePoint, face, advance));
              }
            });
    return new ShapedText(glyphs);
  }

  private static FontFace faceFor(int codePoint, FontFace primary, FontSession fonts, TextStyle style) {
    if (primary.hasGlyph(codePoint)) {
      return primary;
    }
    for (FontFace fallback : fonts.fallbacks(style.fontKey(), style.bold())) {
      if (fallback.hasGlyph(codePoint)) {
        return fallback;
      }
    }
    return primary;
  }

  public List<Glyph> glyphs() {
    return glyphs;
  }

  /** 描けずに欠ける文字（{@link Glyph#isMissing}）。並びの順で、重複を含む。 */
  public List<String> missingCharacters() {
    return glyphs.stream().filter(Glyph::isMissing).map(Glyph::text).toList();
  }

  public boolean isEmpty() {
    return glyphs.isEmpty();
  }

  /** 全体の幅（px）。 */
  public double widthPx() {
    return widthPx(0, glyphs.size());
  }

  /** from から to の手前までの幅（px）。 */
  public double widthPx(int from, int to) {
    double width = 0;
    for (int index = from; index < to; index++) {
      width += glyphs.get(index).advancePx();
    }
    return width;
  }

  public ShapedText slice(int from, int to) {
    return new ShapedText(glyphs.subList(from, to));
  }

  /** 行末の空白を除いた幅（px）。行末の空白は、はみ出しとして数えない。 */
  public double widthWithoutTrailingSpacesPx() {
    int end = glyphs.size();
    while (end > 0 && glyphs.get(end - 1).isSpace()) {
      end--;
    }
    return widthPx(0, end);
  }
}
