package dev.paperloom.pdf.svg;

import dev.paperloom.pdf.image.ImageLimits;
import java.io.IOException;
import java.util.Base64;
import java.util.IdentityHashMap;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.util.Matrix;
import org.w3c.dom.Element;

/**
 * SVG の埋め込みの画像（image 要素の data: の PNG・JPEG）を描く。壊れた base64・読めない画像・上限（ImageLimits）を
 * 超える画像は、ブラウザと同じく描かない（SVG のほかの要素は描く）。
 */
final class SvgImages {

  private final PDDocument pdf;
  /**
   * image 要素ごとの画像。use で同じ画像を何度も描くときに、そのたびに画像を読み直して PDF に入れ直さないようにする
   * （大きな画像を use で繰り返すと、時間も PDF の大きさも参照の数だけ増える）。読めなかった画像は null を入れておく。
   */
  private final Map<Element, PDImageXObject> images = new IdentityHashMap<>();

  SvgImages(PDDocument pdf) {
    this.pdf = pdf;
  }

  /** image 要素を、x・y・width・height の枠に描く。preserveAspectRatio が none でなければ縦横の比を保って中央に置く。 */
  void draw(Element element, SvgStyle style, PDPageContentStream out) throws IOException {
    String href = SvgElements.href(element);
    if (href == null || !href.startsWith("data:")) {
      return;
    }
    int comma = href.indexOf(',');
    if (comma < 0 || !href.substring(0, comma).contains("base64")) {
      return;
    }
    if (!images.containsKey(element)) {
      images.put(element, embeddedImage(href.substring(comma + 1)));
    }
    PDImageXObject image = images.get(element);
    if (image == null) {
      return;
    }
    double x = SvgGeometry.length(element.getAttribute("x"), 0, style.viewportWidth());
    double y = SvgGeometry.length(element.getAttribute("y"), 0, style.viewportHeight());
    double w = SvgGeometry.length(element.getAttribute("width"), image.getWidth(), style.viewportWidth());
    double h = SvgGeometry.length(element.getAttribute("height"), image.getHeight(), style.viewportHeight());
    if (w <= 0 || h <= 0) {
      return;
    }
    if (!"none".equals(element.getAttribute("preserveAspectRatio").trim())) {
      double scale = Math.min(w / image.getWidth(), h / image.getHeight());
      double fitW = image.getWidth() * scale;
      double fitH = image.getHeight() * scale;
      x += (w - fitW) / 2;
      y += (h - fitH) / 2;
      w = fitW;
      h = fitH;
    }
    Matrix matrix = SvgGeometry.matrix(w, 0, 0, -h, x, y + h);
    if (SvgGeometry.isUsable(matrix)) {
      out.drawImage(image, matrix);
    }
  }

  /** base64 の画像を読む。読めないときは null。 */
  private PDImageXObject embeddedImage(String base64) {
    try {
      byte[] data = Base64.getMimeDecoder().decode(base64);
      ImageLimits.checkEncoded(data);
      return PDImageXObject.createFromByteArray(pdf, data, "svg-image");
    } catch (IOException | RuntimeException error) {
      // 壊れた画像で PDFBox が実行時例外を投げることもある。ブラウザと同じく、その画像だけを描かない。
      return null;
    }
  }
}
