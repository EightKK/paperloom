package dev.paperloom.pdf.draw.image;

import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.svg.SvgPlacement;
import dev.paperloom.pdf.svg.SvgRenderer;
import java.util.Collection;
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
  public Collection<String> missingCharacters() {
    return svg.missingCharacters();
  }

  @Override
  public void draw(Canvas canvas, Rect rect) {
    canvas.form(form, placed(rect));
  }

  /** preserveAspectRatio に従って、枠の中で SVG を置く位置と大きさ。 */
  private Rect placed(Rect rect) {
    SvgPlacement placement = SvgPlacement.of(svg.preserveAspectRatio(), svg.width(), svg.height(), rect.width(), rect.height());
    return new Rect(rect.x() + placement.x(), rect.y() + placement.y(), placement.width(), placement.height());
  }
}
