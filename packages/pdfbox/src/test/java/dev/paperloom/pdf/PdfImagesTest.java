package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.plugins.tiff.BaselineTIFFTagSet;
import javax.imageio.plugins.tiff.TIFFDirectory;
import javax.imageio.stream.ImageInputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

/** PDF を画像にする（PdfImages）。書体は要らないので、PDFBox で作った PDF で確かめる。 */
class PdfImagesTest {

  /** 70×40mm のラベルを2ページ。 */
  private static byte[] labelPdf() throws IOException {
    try (PDDocument document = new PDDocument()) {
      PDRectangle size = new PDRectangle(70 / 25.4f * 72, 40 / 25.4f * 72);
      document.addPage(new PDPage(size));
      document.addPage(new PDPage(size));
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      document.save(output);
      return output.toByteArray();
    }
  }

  @Test
  void ページごとのPNGを帳票の大きさと解像度の画素で作る() throws IOException {
    List<byte[]> pages = PdfImages.toPng(labelPdf(), 203, PdfImages.Color.GRAY);
    assertEquals(2, pages.size());
    BufferedImage image = ImageIO.read(new ByteArrayInputStream(pages.get(0)));
    // 70mm・40mm を 203dpi で 559.4・319.7 画素。端数は切り捨てる（PDFBox の PDFRenderer）。
    assertEquals(List.of(559, 319), List.of(image.getWidth(), image.getHeight()));
  }

  @Test
  void 白黒のTIFFは複数ページで解像度を書き込む() throws IOException {
    byte[] tiff = PdfImages.toTiff(labelPdf(), 200, PdfImages.Color.BLACK_AND_WHITE);
    try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(tiff))) {
      ImageReader reader = ImageIO.getImageReaders(input).next();
      reader.setInput(input);
      assertEquals(2, reader.getNumImages(true));
      IIOMetadata metadata = reader.getImageMetadata(0);
      TIFFDirectory directory = TIFFDirectory.createFromMetadata(metadata);
      assertEquals(200, directory.getTIFFField(BaselineTIFFTagSet.TAG_X_RESOLUTION).getAsRational(0)[0]);
      assertEquals(
          BaselineTIFFTagSet.COMPRESSION_CCITT_T_6,
          directory.getTIFFField(BaselineTIFFTagSet.TAG_COMPRESSION).getAsInt(0));
    }
  }

  @Test
  void ページを1枚描くごとに書き出す() throws IOException {
    // 全ページの画像を先に作ると、ページの数だけ大きな画像を持ち続ける（A4 300dpi で1ページ約 35MB）。
    // 書き出しが途中で失敗したら、残りのページは描かない。
    List<Integer> widths = new ArrayList<>();
    assertThrows(
        UncheckedIOException.class,
        () ->
            PdfImages.renderEach(
                labelPdf(),
                203,
                PdfImages.Color.GRAY,
                image -> {
                  widths.add(image.getWidth());
                  throw new IOException("書き出せない");
                }));
    assertEquals(List.of(559), widths);
  }

  @Test
  void 解像度の範囲外は受け付けない() {
    assertThrows(IllegalArgumentException.class, () -> PdfImages.toPng(labelPdf(), 50, PdfImages.Color.COLOR));
  }
}
