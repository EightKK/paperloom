package dev.paperloom.pdf.draw.text;

import dev.paperloom.pdf.draw.ComponentPaths;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.MissingGlyphs;
import dev.paperloom.pdf.draw.canvas.Canvas;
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
public final class TextPainter {

  private TextPainter() {}

  /**
   * 文字を描く。ベースラインは、描ける領域の上端から px の整数の位置にそろえる
   * （小さな文字でも行の位置が揃い、印刷で文字がにじまない）。
   *
   * <p>どの書体にもなくて描けない文字があれば、必ず知らせる（{@link MissingGlyphs}）。部品ごとに知らせ忘れないよう、
   * 場所を引数で求める。
   *
   * @param path 文字を描く部品の場所（{@link ComponentPaths}）
   * @param originX 文字の枠の左端（mm）
   * @param boxTop 文字の枠の上端（mm）
   * @param offsetPx 枠の上端から、行を並べ始める位置までの距離（px。縦の揃えで決まる）
   */
  public static void paint(
      DrawContext context,
      String path,
      TextBlock block,
      double originX,
      double boxTop,
      double offsetPx,
      String color) {
    reportMissing(context, path, block);
    paintLabel(context, block, originX, boxTop, offsetPx, color);
  }

  /** 描けない文字があれば知らせる。自分で文字を描く縦書き（VerticalTextDrawer）からも使う。 */
  static void reportMissing(DrawContext context, String path, TextBlock block) {
    MissingGlyphs.report(
        context, path, block.lines().stream().flatMap(line -> line.text().missingCharacters().stream()).toList());
  }

  /**
   * 描けない文字を知らせずに描く。描けなかった部品の印（Placeholder）の文のためのもの。部品が描けないことは
   * 知らせてあり、印の文に入った値の文字まで知らせると、直すところを取り違える。
   */
  public static void paintLabel(
      DrawContext context, TextBlock block, double originX, double boxTop, double offsetPx, String color) {
    Canvas canvas = context.canvas();
    FontSession fonts = context.fonts();
    TextStyle style = block.style();
    boolean syntheticBold = fonts.needsSyntheticBold(style.fontKey(), style.bold());
    double spacingMm = Units.pxToMm(style.letterSpacingEm() * style.sizePx());
    for (TextBlock.Line line : block.lines()) {
      double topPx = LineMetrics.mmToLayoutUnit(boxTop - context.pixelOriginY());
      double baselinePx = topPx + offsetPx + line.baselinePx();
      double baseline = context.pixelOriginY() + Units.pxToMm(Math.round(baselinePx));
      double cursorPx = line.xPx();
      List<ShapedText.Glyph> glyphs = line.text().glyphs();
      int start = 0;
      while (start < glyphs.size()) {
        int end = runEnd(line, start);
        String text = textOf(glyphs, start, end);
        FontFace face = glyphs.get(start).face();
        if (!text.isBlank() && glyphs.get(start).isDrawable()) {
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
          cursorPx += glyphs.get(index).advancePx() + line.gapPx(index);
        }
        start = end;
      }
    }
  }

  /** 同じ書体で、途中に間隔を足さずに続く文字の終わり。 */
  private static int runEnd(TextBlock.Line line, int start) {
    List<ShapedText.Glyph> glyphs = line.text().glyphs();
    int end = start + 1;
    while (end < glyphs.size()
        && glyphs.get(end).face() == glyphs.get(start).face()
        && glyphs.get(end).isDrawable() == glyphs.get(start).isDrawable()
        && line.gapPx(end - 1) == 0) {
      end++;
    }
    return end;
  }

  private static String textOf(List<ShapedText.Glyph> glyphs, int start, int end) {
    StringBuilder text = new StringBuilder();
    for (int index = start; index < end; index++) {
      text.append(glyphs.get(index).text());
    }
    return text.toString();
  }
}
