package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;

/**
 * 描けなかった部品（画像がない、バーコードにできない値）の代わりに描く印。
 * 印刷しても誤りが分かるよう、赤い破線の枠と理由を描く。
 */
final class Placeholder {

  private static final String COLOR = "#b00020";
  private static final String FILL = "#fde8e8";
  private static final double FONT_PT = 6;

  private Placeholder() {}

  static void draw(Rect rect, String message, DrawContext context) {
    Canvas canvas = context.canvas();
    canvas.fillRect(rect, FILL);
    Rect border = rect.inset(0.1);
    double[] dash = {1, 0.6};
    canvas.line(border.x(), border.y(), border.right(), border.y(), 0.2, COLOR, dash, 0);
    canvas.line(border.right(), border.y(), border.right(), border.bottom(), 0.2, COLOR, dash, 0);
    canvas.line(border.right(), border.bottom(), border.x(), border.bottom(), 0.2, COLOR, dash, 0);
    canvas.line(border.x(), border.bottom(), border.x(), border.y(), 0.2, COLOR, dash, 0);
    Rect inner = rect.inset(0.5);
    TextStyle style = new TextStyle(context.font(), false, FONT_PT, 1.2, 0);
    TextBlock block =
        TextBlock.layout(message, style, context.fonts(), Units.mmToPx(inner.width()), true, "center");
    double offsetPx = TextDrawer.verticalOffsetPx("middle", inner.height(), block);
    canvas.save();
    canvas.clip(rect);
    TextPainter.paint(context, block, inner.x(), inner.y(), offsetPx, COLOR);
    canvas.restore();
  }
}
