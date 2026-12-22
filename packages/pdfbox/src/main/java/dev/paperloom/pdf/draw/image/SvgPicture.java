package dev.paperloom.pdf.draw.image;

import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.svg.SvgRenderer;
import java.util.Locale;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;

/**
 * SVG の画像。ベクターのまま PDF のフォーム XObject にし、1つの PDF の中で使い回す。
 * 枠への収め方は SVG の preserveAspectRatio に従う（既定は中央に収める xMidYMid meet）。
 */
final class SvgPicture implements Picture {

  private final SvgRenderer svg;
  private final PDFormXObject form;

  /**
   * @param form svg を描いたフォーム。読み込むとき（ImageStore）に作っておき、描くときに誤りが起きないようにする
   */
  SvgPicture(SvgRenderer svg, PDFormXObject form) {
    this.svg = svg;
    this.form = form;
  }

  @Override
  public double width() {
    return svg.width();
  }

  @Override
  public double height() {
    return svg.height();
  }

  @Override
  public void draw(Canvas canvas, Rect rect) {
    canvas.form(form, placed(rect));
  }

  /** preserveAspectRatio に従って、枠の中で SVG を置く位置と大きさ。 */
  private Rect placed(Rect rect) {
    String spec = svg.preserveAspectRatio().trim().toLowerCase(Locale.ROOT);
    if (spec.startsWith("none")) {
      return rect;
    }
    double scaleX = rect.width() / svg.width();
    double scaleY = rect.height() / svg.height();
    double scale = spec.endsWith("slice") ? Math.max(scaleX, scaleY) : Math.min(scaleX, scaleY);
    double width = svg.width() * scale;
    double height = svg.height() * scale;
    String align = spec.isEmpty() ? "xmidymid" : spec.split("\\s+")[0];
    double x = rect.x() + (align.startsWith("xmin") ? 0 : align.startsWith("xmax") ? rect.width() - width : (rect.width() - width) / 2);
    double y = rect.y() + (align.endsWith("ymin") ? 0 : align.endsWith("ymax") ? rect.height() - height : (rect.height() - height) / 2);
    return new Rect(x, y, width, height);
  }
}
