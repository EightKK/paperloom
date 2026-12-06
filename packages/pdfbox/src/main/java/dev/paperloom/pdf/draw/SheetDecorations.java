package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.values.Conditions;
import dev.paperloom.pdf.values.ScalarValues;
import dev.paperloom.pdf.values.ValueResolver;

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
    Picture picture = context.images().picture(background.string("src"));
    if (picture == null) {
      Placeholder.draw(paper, "下地の画像なし：" + background.string("src"), context);
      return;
    }
    Canvas canvas = context.canvas();
    canvas.save();
    double opacity = background.number("opacity", Defaults.BACKGROUND_OPACITY);
    if (opacity < 1) {
      canvas.opacity(opacity);
    }
    canvas.clip(paper);
    picture.draw(canvas, paper);
    canvas.restore();
  }

  /**
   * 透かしを、本体の領域（ラベル用紙では1面）の中央に、内容の上へ重ねて描く。
   * when を満たさないときと、値が空のときは描かない。
   */
  public static void watermark(JsonObject watermark, Rect area, DrawContext context) {
    if (!Conditions.isVisible(watermark, context.scope())) {
      return;
    }
    String text = watermarkText(watermark, context);
    if (text.isEmpty()) {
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
    Canvas canvas = context.canvas();
    canvas.save();
    canvas.clip(area);
    canvas.opacity(watermark.number("opacity", Defaults.WATERMARK_OPACITY));
    // 帳票定義の角度は右上がりが正。Canvas の rotate は時計回りが正なので符号を逆にする。
    canvas.rotate(centerX, centerY, -watermark.number("angleDeg", Defaults.WATERMARK_ANGLE_DEG));
    TextPainter.paint(
        context,
        block,
        centerX - widthMm / 2,
        centerY - heightMm / 2,
        0,
        watermark.string("color", Defaults.WATERMARK_COLOR));
    canvas.restore();
  }

  private static String watermarkText(JsonObject watermark, DrawContext context) {
    if (watermark.has("text")) {
      return watermark.string("text");
    }
    Object value = watermark.has("field") ? ValueResolver.resolve(watermark.string("field"), context.scope()) : null;
    return value == null ? "" : ScalarValues.toJsString(value);
  }
}
