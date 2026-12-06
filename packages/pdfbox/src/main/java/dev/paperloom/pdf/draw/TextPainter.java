package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.text.FontFace;
import dev.paperloom.pdf.text.FontSession;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.ShapedText;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import java.util.List;

/**
 * 並べた文字（TextBlock）をページに描く。
 * 書体が変わるところ（代わりのフォント）と、均等割付で間隔を足すところで描く単位を分ける。
 */
final class TextPainter {

  private TextPainter() {}

  /**
   * 文字を描く。ベースラインは、描ける領域の上端から px の整数の位置にそろえる
   * （小さな文字でも行の位置が揃い、印刷で文字がにじまない）。
   *
   * @param originX 文字の枠の左端（mm）
   * @param boxTop 文字の枠の上端（mm）
   * @param offsetPx 枠の上端から、行を並べ始める位置までの距離（px。縦の揃えで決まる）
   */
  static void paint(
      DrawContext context, TextBlock block, double originX, double boxTop, double offsetPx, String color) {
    Canvas canvas = context.canvas();
    FontSession fonts = context.fonts();
    TextStyle style = block.style();
    boolean syntheticBold = fonts.needsSyntheticBold(style.fontKey(), style.bold());
    double spacingMm = Units.pxToMm(style.letterSpacingEm() * style.sizePx());
    for (TextBlock.Line line : block.lines()) {
      double topPx = LineMetrics.toLayoutUnit(Units.mmToPx(boxTop - context.pixelOriginY()));
      double baselinePx = topPx + offsetPx + line.baselinePx();
      double baseline = context.pixelOriginY() + Units.pxToMm(Math.round(baselinePx));
      double cursorPx = line.xPx();
      List<ShapedText.Glyph> glyphs = line.text().glyphs();
      int start = 0;
      while (start < glyphs.size()) {
        int end = runEnd(glyphs, start, line.gapsPx());
        String text = textOf(glyphs, start, end);
        FontFace face = glyphs.get(start).face();
        // どの書体にもない文字は描かない（幅だけ空ける）。書式の文字（幅 0）も描かない。
        if (!text.isBlank() && isDrawable(glyphs.get(start))) {
          canvas.text(
              text,
              face.pdfFont(),
              style.sizePt(),
              originX + Units.pxToMm(cursorPx),
              baseline,
              color,
              spacingMm,
              syntheticBold);
        }
        for (int index = start; index < end; index++) {
          cursorPx += glyphs.get(index).advancePx() + gapOf(line.gapsPx(), index);
        }
        start = end;
      }
    }
  }

  /** 同じ書体で、途中に間隔を足さずに続く文字の終わり。 */
  private static int runEnd(List<ShapedText.Glyph> glyphs, int start, double[] gaps) {
    int end = start + 1;
    while (end < glyphs.size()
        && glyphs.get(end).face() == glyphs.get(start).face()
        && isDrawable(glyphs.get(end)) == isDrawable(glyphs.get(start))
        && gapOf(gaps, end - 1) == 0) {
      end++;
    }
    return end;
  }

  /**
   * 描く文字か。書式の文字（ソフトハイフン・ゼロ幅スペース・異体字セレクタなど）は、書体に字形があっても描かない。
   * ブラウザは描かないので、書体のソフトハイフンの字形や .notdef の四角を描くと見た目が違ってしまう。
   */
  private static boolean isDrawable(ShapedText.Glyph glyph) {
    return !glyph.isInvisible() && glyph.face().hasGlyph(glyph.codePoint());
  }

  private static double gapOf(double[] gaps, int index) {
    return gaps == null ? 0 : gaps[index];
  }

  private static String textOf(List<ShapedText.Glyph> glyphs, int start, int end) {
    StringBuilder text = new StringBuilder();
    for (int index = start; index < end; index++) {
      text.append(glyphs.get(index).text());
    }
    return text.toString();
  }
}
