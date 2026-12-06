package dev.paperloom.pdf;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.plugins.tiff.BaselineTIFFTagSet;
import javax.imageio.plugins.tiff.TIFFDirectory;
import javax.imageio.plugins.tiff.TIFFField;
import javax.imageio.plugins.tiff.TIFFTag;
import javax.imageio.stream.ImageOutputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

/**
 * PDF を画像にする。FAX で送る、画像で保管する、PDF を開けない端末で見る、などに使う。
 * 画像には解像度を書き込み、印刷したときに帳票の大きさ（mm）のまま出るようにする。
 *
 * <pre>{@code
 * byte[] pdf = renderer.render(definition, records);
 * List<byte[]> pages = PdfImages.toPng(pdf, 200, PdfImages.Color.GRAY);
 * byte[] fax = PdfImages.toTiff(pdf, 200, PdfImages.Color.BLACK_AND_WHITE);  // CCITT G4 で圧縮
 * }</pre>
 */
public final class PdfImages {

  /** 画像の色。 */
  public enum Color {
    /** カラー（RGB）。 */
    COLOR(ImageType.RGB, "LZW"),
    /** 灰色（8 ビット）。 */
    GRAY(ImageType.GRAY, "LZW"),
    /** 白黒の2値。TIFF は FAX と同じ CCITT G4 で圧縮する。 */
    BLACK_AND_WHITE(ImageType.BINARY, "CCITT T.6");

    private final ImageType type;
    private final String tiffCompression;

    Color(ImageType type, String tiffCompression) {
      this.type = type;
      this.tiffCompression = tiffCompression;
    }
  }

  /** 解像度の範囲。72dpi 未満は文字が読めず、1200dpi を超える画像は帳票では使わない。 */
  private static final int MIN_DPI = 72;
  private static final int MAX_DPI = 1200;
  private static final double MM_PER_INCH = 25.4;

  /** 描いた1ページの画像を受け取る処理。 */
  @FunctionalInterface
  interface PageSink {
    void accept(BufferedImage image) throws IOException;
  }

  private PdfImages() {}

  /** ページごとの PNG（ページの順）。 */
  public static List<byte[]> toPng(byte[] pdf, int dpi, Color color) {
    List<byte[]> pages = new ArrayList<>();
    renderEach(pdf, dpi, color, image -> pages.add(writePng(image, dpi)));
    return pages;
  }

  /** 全ページを1つの TIFF（複数ページ）にする。白黒は CCITT G4、ほかは LZW で圧縮する。 */
  public static byte[] toTiff(byte[] pdf, int dpi, Color color) {
    requireDpi(dpi);
    ImageWriter writer = ImageIO.getImageWritersByFormatName("tiff").next();
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
      writer.setOutput(output);
      ImageWriteParam param = writer.getDefaultWriteParam();
      param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      param.setCompressionType(color.tiffCompression);
      writer.prepareWriteSequence(null);
      renderEach(
          pdf,
          dpi,
          color,
          image -> writer.writeToSequence(new IIOImage(image, null, tiffMetadata(writer, image, param, dpi)), param));
      writer.endWriteSequence();
    } catch (IOException error) {
      throw new UncheckedIOException("TIFF を書き出せません", error);
    } finally {
      writer.dispose();
    }
    return bytes.toByteArray();
  }

  /**
   * 1ページずつ画像にして sink に渡す。全ページの画像を先に作ると、A4 を 300dpi で描いた画像が1ページで約 35MB に
   * なり、ページの数だけメモリを使い続ける。1ページずつ書き出せば、同時に持つ画像は1ページ分で済む。
   */
  static void renderEach(byte[] pdf, int dpi, Color color, PageSink sink) {
    requireDpi(dpi);
    try (PDDocument document = Loader.loadPDF(pdf)) {
      PDFRenderer renderer = new PDFRenderer(document);
      for (int page = 0; page < document.getNumberOfPages(); page++) {
        sink.accept(renderer.renderImageWithDPI(page, dpi, color.type));
      }
    } catch (IOException error) {
      throw new UncheckedIOException("PDF を画像にできません", error);
    }
  }

  private static void requireDpi(int dpi) {
    if (dpi < MIN_DPI || dpi > MAX_DPI) {
      throw new IllegalArgumentException("dpi は " + MIN_DPI + "〜" + MAX_DPI + " にしてください");
    }
  }

  /** PNG。pHYs（1メートルあたりの画素の数）に解像度を書く。 */
  private static byte[] writePng(BufferedImage image, int dpi) {
    ImageWriter writer = ImageIO.getImageWritersByFormatName("png").next();
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
      writer.setOutput(output);
      ImageWriteParam param = writer.getDefaultWriteParam();
      IIOMetadata metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), param);
      IIOMetadataNode physical = new IIOMetadataNode("pHYs");
      String perMeter = Integer.toString((int) Math.round(dpi / MM_PER_INCH * 1000));
      physical.setAttribute("pixelsPerUnitXAxis", perMeter);
      physical.setAttribute("pixelsPerUnitYAxis", perMeter);
      physical.setAttribute("unitSpecifier", "meter");
      IIOMetadataNode root = new IIOMetadataNode("javax_imageio_png_1.0");
      root.appendChild(physical);
      metadata.mergeTree("javax_imageio_png_1.0", root);
      writer.write(null, new IIOImage(image, null, metadata), param);
    } catch (IOException error) {
      throw new UncheckedIOException("PNG を書き出せません", error);
    } finally {
      writer.dispose();
    }
    return bytes.toByteArray();
  }

  /** TIFF の解像度（XResolution・YResolution、単位はインチ）。 */
  private static IIOMetadata tiffMetadata(ImageWriter writer, BufferedImage image, ImageWriteParam param, int dpi)
      throws IOException {
    IIOMetadata metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), param);
    TIFFDirectory directory = TIFFDirectory.createFromMetadata(metadata);
    BaselineTIFFTagSet tags = BaselineTIFFTagSet.getInstance();
    long[][] resolution = {{dpi, 1}};
    directory.addTIFFField(
        new TIFFField(tags.getTag(BaselineTIFFTagSet.TAG_X_RESOLUTION), TIFFTag.TIFF_RATIONAL, 1, resolution));
    directory.addTIFFField(
        new TIFFField(tags.getTag(BaselineTIFFTagSet.TAG_Y_RESOLUTION), TIFFTag.TIFF_RATIONAL, 1, resolution));
    directory.addTIFFField(
        new TIFFField(
            tags.getTag(BaselineTIFFTagSet.TAG_RESOLUTION_UNIT),
            TIFFTag.TIFF_SHORT,
            1,
            new char[] {(char) BaselineTIFFTagSet.RESOLUTION_UNIT_INCH}));
    return directory.getAsMetadata();
  }
}
