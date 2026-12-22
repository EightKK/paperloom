package dev.paperloom.pdf.draw.image;

import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/**
 * PDF に埋め込んだラスタ画像。
 *
 * @param orientation JPEG の EXIF の向き（1〜8。ほかは 1）。画像は保存した向きのまま持ち、描くときに直す
 */
record RasterPicture(PDImageXObject image, int orientation) implements Picture {

  RasterPicture(PDImageXObject image) {
    this(image, 1);
  }

  /** 向き 5〜8 は、直すと縦と横が入れ替わる（contain・cover の縦横の比は、直した後の形で決める）。 */
  private boolean swapped() {
    return orientation >= 5 && orientation <= 8;
  }

  @Override
  public double width() {
    return swapped() ? image.getHeight() : image.getWidth();
  }

  @Override
  public double height() {
    return swapped() ? image.getWidth() : image.getHeight();
  }

  @Override
  public void draw(Canvas canvas, Rect rect) {
    canvas.image(image, rect, orientation);
  }
}
