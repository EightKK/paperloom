package dev.paperloom.pdf.draw.text;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.FontFace;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.ShapedText;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextFitter;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import java.util.List;

/**
 * 縦書きの text 部品（writingMode: vertical）を描く。
 *
 * <ul>
 *   <li>行（列）は右から左へ並ぶ。列の幅は行の高さ（lineHeight）
 *   <li>漢字・かな・全角の文字は立て、句読点やかっこは縦書きの字形にする
 *   <li>英数字は時計回りに 90 度倒す（textOrientation: upright なら立てる）
 *   <li>align は列の中の上下の揃え（left は上）、verticalAlign は列の並びの左右の揃え（top は右）
 * </ul>
 */
final class VerticalTextDrawer {

  private VerticalTextDrawer() {}

  /** 縦書きの文字を描く。背景の塗りは TextDrawer が描く。 */
  static void draw(JsonObject text, String path, Rect rect, DrawContext context) {
    Canvas canvas = context.canvas();
    TextBlock block = layout(text, rect, context);
    TextPainter.reportMissing(context, path, block);
    context.trace().text(TextDrawer.contentOf(text, context), block);
    if (TextDrawer.checksOverflow(text)) {
      context.trace().textOverflow(block, Units.mmToPx(rect.height()), Units.mmToPx(rect.width()), true);
    }
    // 縦書きの行（列）は右から左へ並ぶので、列の並びの揃えは枠の幅の中で、右端から測る。
    double startPx = TextDrawer.verticalOffsetPx(text.string("verticalAlign", Defaults.VERTICAL_ALIGN), rect.width(), block);
    String color = text.string("color", Defaults.TEXT_COLOR);
    canvas.save();
    canvas.clip(rect);
    double origin = context.pixelOriginY();
    double rightPx = LineMetrics.mmToLayoutUnit(rect.right() - origin);
    for (TextBlock.Line column : block.lines()) {
      double centerX = origin + Units.pxToMm(rightPx - startPx - column.baselinePx());
      paintColumn(context, block.style(), column, centerX, rect.y(), color);
    }
    canvas.restore();
  }

  /** 縦書きで並べる。fit の扱いは横書きと同じで、向きだけが入れ替わる。 */
  static TextBlock layout(JsonObject text, Rect rect, DrawContext context) {
    String content = TextDrawer.contentOf(text, context);
    String align = text.string("align", Defaults.HORIZONTAL_ALIGN);
    boolean upright = "upright".equals(text.string("textOrientation", Defaults.TEXT_ORIENTATION));
    double lengthPx = Units.mmToPx(rect.height());
    // 行の長さは枠の高さ、行の並びは枠の幅と比べる。
    return TextFitter.fit(
        text.string("fit", Defaults.TEXT_FIT),
        (size, wrap) -> TextBlock.layoutVertical(content, size, context.fonts(), lengthPx, wrap, align, upright),
        TextDrawer.styleOf(text, context),
        text.number("minFontPt", Defaults.SHRINK_MIN_FONT_PT),
        lengthPx,
        Units.mmToPx(rect.width()));
  }

  /**
   * 1列を上から描く。立てる文字は列の中心に字の幅の中央を合わせ、
   * 倒す文字は字の高さ（ascent＋descent）の中央を列の中心に合わせる。
   */
  private static void paintColumn(
      DrawContext context, TextStyle style, TextBlock.Line column, double centerX, double top, String color) {
    Canvas canvas = context.canvas();
    boolean syntheticBold = context.fonts().needsSyntheticBold(style.fontKey(), style.bold());
    double sizePx = style.sizePx();
    double origin = context.pixelOriginY();
    // 列の書き始めは px の整数にそろえ、字はそこから送りの和だけ下に置く（Chrome と同じ）。
    double yPx = Math.round(LineMetrics.mmToLayoutUnit(top - origin) + column.xPx());
    List<ShapedText.Glyph> glyphs = column.text().glyphs();
    for (int index = 0; index < glyphs.size(); index++) {
      ShapedText.Glyph glyph = glyphs.get(index);
      FontFace face = glyph.face();
      double y = origin + Units.pxToMm(yPx);
      // 書式の文字（幅 0）は、書体に字形があっても描かない（ブラウザと同じ）。
      if (!glyph.isSpace() && !glyph.isInvisible() && face.hasGlyph(glyph.codePoint())) {
        if (face.isVertical()) {
          double widthMm = Units.pxToMm(face.advanceEm(glyph.codePoint()) * sizePx);
          double baseline = y + Units.pxToMm(face.verticalOriginPx(glyph.codePoint(), sizePx));
          canvas.text(
              glyph.text(), face.pdfFont(), style.sizePt(), centerX - widthMm / 2, baseline, color, 0, syntheticBold);
        } else {
          double baselineX = centerX - Units.pxToMm((face.ascentEm() - face.descentEm()) / 2 * sizePx);
          canvas.text(glyph.text(), face.pdfFont(), style.sizePt(), baselineX, y, color, 0, syntheticBold, 90);
        }
      }
      yPx += glyph.advancePx() + column.gapPx(index);
    }
  }
}
