package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.text.TextDrawer;
import dev.paperloom.pdf.draw.text.TextPainter;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.trace.TraceEntry;
import dev.paperloom.pdf.validation.Issue;

/**
 * 描けなかった部品（画像がない、バーコードにできない値）の代わりに描く印。
 * 印刷しても誤りが分かるよう、赤い破線の枠と理由を描く。
 *
 * <p>印を描くときは、必ず問題も知らせる（{@link DrawContext#report}）。vue の ErrorPlaceholder.vue が診断の属性を
 * 付けるのと同じく、知らせるのをここだけにして、部品ごとに知らせ忘れないようにする。
 */
public final class Placeholder {

  private static final String COLOR = "#b00020";
  private static final String FILL = "#fde8e8";
  private static final double FONT_PT = 6;
  /** 理由の文字の行の高さ（文字の大きさに対する倍率）。 */
  private static final double LINE_HEIGHT = 1.2;
  /** 破線の枠の太さ（mm）。枠は、線の太さの半分だけ内側を通す（線の部品と同じ）。 */
  private static final double BORDER_MM = 0.2;
  /** 枠と理由の文字の間隔（mm）。 */
  private static final double TEXT_INSET_MM = 0.5;

  private Placeholder() {}

  /** 問題を知らせ、問題の message を印に描く。 */
  public static void draw(Rect rect, Issue issue, DrawContext context) {
    draw(rect, issue, issue.message(), context);
  }

  /**
   * 問題を知らせ、印を描く。
   *
   * @param label 印に描く文（ブラウザの代わりの表示と同じく、message より短いことがある）
   */
  public static void draw(Rect rect, Issue issue, String label, DrawContext context) {
    context.report(issue);
    context.trace().notDrawn(TraceEntry.HiddenReason.RENDER_ERROR);
    Canvas canvas = context.canvas();
    canvas.fillRect(rect, FILL);
    Rect border = rect.inset(BORDER_MM / 2);
    double[] dash = ShapeDrawer.dashOf("dashed", BORDER_MM);
    canvas.line(border.x(), border.y(), border.right(), border.y(), BORDER_MM, COLOR, dash, Canvas.CAP_BUTT);
    canvas.line(border.right(), border.y(), border.right(), border.bottom(), BORDER_MM, COLOR, dash, Canvas.CAP_BUTT);
    canvas.line(border.right(), border.bottom(), border.x(), border.bottom(), BORDER_MM, COLOR, dash, Canvas.CAP_BUTT);
    canvas.line(border.x(), border.bottom(), border.x(), border.y(), BORDER_MM, COLOR, dash, Canvas.CAP_BUTT);
    Rect inner = rect.inset(TEXT_INSET_MM);
    TextStyle style = new TextStyle(context.font(), false, FONT_PT, LINE_HEIGHT, 0);
    TextBlock block =
        TextBlock.layout(label, style, context.fonts(), Units.mmToPx(inner.width()), true, "center");
    double offsetPx = TextDrawer.verticalOffsetPx("middle", inner.height(), block);
    canvas.save();
    canvas.clip(rect);
    TextPainter.paintLabel(context, block, inner.x(), inner.y(), offsetPx, COLOR);
    canvas.restore();
  }
}
