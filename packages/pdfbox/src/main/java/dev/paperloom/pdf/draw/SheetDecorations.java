package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.image.Picture;
import dev.paperloom.pdf.draw.text.TextPainter;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.trace.TraceEntry.HiddenReason;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.values.ComponentText;
import dev.paperloom.pdf.values.Conditions;

/**
 * 用紙全体にかかわる描画：下地（background）と透かし（watermark）。
 */
public final class SheetDecorations {

  /** 透かしの行の高さ（文字の大きさに対する倍率）。 */
  private static final double WATERMARK_LINE_HEIGHT = 1.2;

  private SheetDecorations() {}

  /**
   * 下地を用紙全体に描く。読めない画像は「下地の画像なし」の印にする。
   *
   * @param paper 用紙全体の枠（mm）
   */
  public static void background(JsonObject background, Rect paper, DrawContext context) {
    String src = background.string("src");
    context.trace().part("background", ComponentPaths.BACKGROUND, background, paper);
    Picture picture = context.images().picture(src);
    if (picture == null) {
      // code と message はブラウザ（FormSheet.vue の下地）と同じにする。
      Issue issue = Issue.error("render.asset_missing", ComponentPaths.BACKGROUND, "下地の画像「" + src + "」を読み込めません");
      Placeholder.draw(paper, issue, "下地の画像なし：" + src, context);
      return;
    }
    Canvas canvas = context.canvas();
    canvas.save();
    double opacity = background.number("opacity", Defaults.BACKGROUND_OPACITY);
    if (opacity < 1) {
      canvas.opacity(opacity);
    }
    canvas.clip(paper);
    MissingGlyphs.report(context, ComponentPaths.BACKGROUND, picture.missingCharacters());
    picture.draw(canvas, paper);
    canvas.restore();
  }

  /**
   * 透かしを、本体の領域（ラベル用紙では1面）の中央に、内容の上へ重ねて描く。
   * when を満たさないときと、値が空のときは描かない。
   */
  public static void watermark(JsonObject watermark, Rect area, DrawContext context) {
    if (!Conditions.isVisible(watermark, context.scope())) {
      hideWatermark(watermark, HiddenReason.CONDITION, context);
      return;
    }
    String text = ComponentText.unformattedTextOf(watermark, context.scope());
    if (text.isEmpty()) {
      hideWatermark(watermark, HiddenReason.EMPTY_VALUE, context);
      return;
    }
    TextStyle style =
        new TextStyle(
            context.fontOf(watermark),
            watermark.bool("bold", Defaults.WATERMARK_BOLD),
            watermark.number("fontPt", Defaults.WATERMARK_FONT_PT),
            WATERMARK_LINE_HEIGHT,
            0);
    double widthPx = TextBlock.maxContentWidthPx(text, style, context.fonts());
    TextBlock block = TextBlock.layout(text, style, context.fonts(), widthPx, false, "center");
    double widthMm = Units.pxToMm(widthPx);
    double heightMm = Units.pxToMm(block.heightPx());
    double centerX = area.x() + area.width() / 2;
    double centerY = area.y() + area.height() / 2;
    double angleDeg = watermark.number("angleDeg", Defaults.WATERMARK_ANGLE_DEG);
    Rect bounds = rotatedBounds(centerX, centerY, widthMm, heightMm, angleDeg);
    context.trace().part("watermark", ComponentPaths.WATERMARK, watermark, bounds);
    context.trace().text(text, block);
    Canvas canvas = context.canvas();
    canvas.save();
    canvas.clip(area);
    canvas.opacity(watermark.number("opacity", Defaults.WATERMARK_OPACITY));
    // 帳票定義の角度は右上がりが正。Canvas の rotate は時計回りが正なので符号を逆にする。
    canvas.rotate(centerX, centerY, -angleDeg);
    TextPainter.paint(
        context,
        ComponentPaths.WATERMARK,
        block,
        centerX - widthMm / 2,
        centerY - heightMm / 2,
        0,
        watermark.string("color", Defaults.WATERMARK_COLOR));
    canvas.restore();
  }

  private static void hideWatermark(JsonObject watermark, HiddenReason reason, DrawContext context) {
    context.trace().hiddenPart("watermark", ComponentPaths.WATERMARK, watermark, reason);
  }

  /** 中央を中心に回した四角形の、外接矩形。 */
  private static Rect rotatedBounds(double centerX, double centerY, double width, double height, double angleDeg) {
    double cos = Math.abs(Math.cos(Math.toRadians(angleDeg)));
    double sin = Math.abs(Math.sin(Math.toRadians(angleDeg)));
    double boundsWidth = width * cos + height * sin;
    double boundsHeight = width * sin + height * cos;
    return new Rect(centerX - boundsWidth / 2, centerY - boundsHeight / 2, boundsWidth, boundsHeight);
  }
}
