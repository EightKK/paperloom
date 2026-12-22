package dev.paperloom.pdf.draw.image;

import dev.paperloom.pdf.image.ExifOrientation;
import dev.paperloom.pdf.image.ImageLimits;
import dev.paperloom.pdf.image.WebpDecoder;
import dev.paperloom.pdf.svg.SvgRenderer;
import dev.paperloom.pdf.text.FontSession;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/**
 * 画像（image 部品の src、下地の src）を読み込み、1つの PDF の中で同じ画像を使い回す。
 * PNG・JPEG・WebP（自前のデコーダ）・SVG（ベクターのまま）を読める。
 */
public final class ImageStore {

  private final PDDocument document;
  private final FontSession fonts;
  private final Function<String, byte[]> loader;
  private final Map<String, Picture> loaded = new HashMap<>();

  /**
   * @param fonts SVG の中の文字を描く書体
   * @param loader src（帳票定義の相対パス）から画像のバイト列を読む関数。見つからなければ null
   */
  public ImageStore(PDDocument document, FontSession fonts, Function<String, byte[]> loader) {
    this.document = document;
    this.fonts = fonts;
    this.loader = loader;
  }

  /**
   * 画像。読めないとき・大きさが上限（{@link ImageLimits}）を超えるときは null（描画側は「画像なし」を描く）。
   * 画像は外から差し替えられるデータなので、どんな画像でも例外で帳票を止めない。
   */
  public Picture picture(String src) {
    if (loaded.containsKey(src)) {
      return loaded.get(src);
    }
    Picture picture = null;
    byte[] data = loader.apply(src);
    if (data != null) {
      try {
        picture = decode(src, data);
      } catch (IOException | RuntimeException error) {
        picture = null;
      }
    }
    loaded.put(src, picture);
    return picture;
  }

  private Picture decode(String src, byte[] data) throws IOException {
    if (isSvg(src, data)) {
      SvgRenderer svg = SvgRenderer.parse(data, document, fonts);
      // 描く中身（フォーム XObject）も読み込むときに作る。SVG の誤りや上限を超える SVG を、
      // ページを描く途中の例外にせず、ここで「画像なし」にするため。
      return new SvgPicture(svg, svg.toForm());
    }
    if (WebpDecoder.isWebp(data)) {
      BufferedImage image = WebpDecoder.decode(data);
      return new RasterPicture(LosslessFactory.createFromImage(document, image));
    }
    // PDFBox は取り込むときに画素の配列を作るので、見出しの大きさを先に確かめる。
    ImageLimits.checkEncoded(data);
    PDImageXObject image = PDImageXObject.createFromByteArray(document, data, src);
    // ブラウザの img は EXIF の向きを直して描くので、JPEG は同じ向きで描く（PNG・WebP の向きの情報は、ブラウザと同じく扱わない）。
    boolean jpeg = "jpg".equals(image.getSuffix()) || "jpeg".equals(image.getSuffix());
    return new RasterPicture(image, jpeg ? ExifOrientation.read(data) : 1);
  }

  private static boolean isSvg(String src, byte[] data) {
    if (src.toLowerCase(Locale.ROOT).endsWith(".svg")) {
      return true;
    }
    String head = new String(data, 0, Math.min(data.length, 256), StandardCharsets.UTF_8).stripLeading();
    return head.startsWith("<?xml") || head.startsWith("<svg");
  }
}
