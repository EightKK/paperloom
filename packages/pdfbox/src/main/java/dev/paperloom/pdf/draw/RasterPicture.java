package dev.paperloom.pdf.draw;

import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/** PDF に埋め込んだラスタ画像。 */
record RasterPicture(PDImageXObject image) implements Picture {

  @Override
  public double width() {
    return image.getWidth();
  }

  @Override
  public double height() {
    return image.getHeight();
  }

  @Override
  public void draw(Canvas canvas, Rect rect) {
    canvas.image(image, rect);
  }
}
