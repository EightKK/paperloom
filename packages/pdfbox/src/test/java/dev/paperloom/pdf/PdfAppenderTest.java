package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;

/** 帳票の後ろに、ほかの PDF のページをつなぐ。書体を使わないので、いつでも動かす。 */
class PdfAppenderTest {

  @Test
  void ページの木から引き継ぐリソースもつないだページに持たせる() throws IOException {
    byte[] attachment = pdfWithInheritedImage();
    List<String> expected = xObjectNames(attachment);
    assertFalse(expected.isEmpty(), "つなぐ PDF の画像を、ページの木から引き継いで参照できること");

    byte[] merged;
    List<PDDocument> sources = new ArrayList<>();
    try (PDDocument document = new PDDocument()) {
      PdfAppender.append(document, List.of(new RenderOptions.AppendedPdf("図面", attachment)), sources);
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      document.save(output);
      merged = output.toByteArray();
    } finally {
      for (PDDocument source : sources) {
        source.close();
      }
    }
    assertEquals(expected, xObjectNames(merged));
  }

  @Test
  void ページのない_PDF_をつないでもしおりを付けない() throws IOException {
    ByteArrayOutputStream empty = new ByteArrayOutputStream();
    try (PDDocument document = new PDDocument()) {
      document.save(empty);
    }
    List<PDDocument> sources = new ArrayList<>();
    try (PDDocument document = new PDDocument()) {
      document.addPage(new PDPage(PDRectangle.A6));
      RenderOptions.AppendedPdf pdf = new RenderOptions.AppendedPdf("空", empty.toByteArray());
      // しおりの行き先のページがないと、しおりを作るときに例外になる。
      assertEquals(List.of(), PdfAppender.append(document, List.of(pdf), sources));
      assertEquals(1, document.getNumberOfPages());
    } finally {
      for (PDDocument source : sources) {
        source.close();
      }
    }
  }

  /**
   * 画像を描いた1ページの PDF。画像のリソースはページではなく、親（ページの木）に置く。
   * PDF の仕様で認められた形で、こう書き出すソフトがある。
   */
  private static byte[] pdfWithInheritedImage() throws IOException {
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(PDRectangle.A6);
      document.addPage(page);
      PDImageXObject image =
          LosslessFactory.createFromImage(document, new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB));
      try (PDPageContentStream content = new PDPageContentStream(document, page)) {
        content.drawImage(image, 10, 10, 50, 50);
      }
      COSBase resources = page.getCOSObject().getDictionaryObject(COSName.RESOURCES);
      page.getCOSObject().removeItem(COSName.RESOURCES);
      document.getPages().getCOSObject().setItem(COSName.RESOURCES, resources);
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      document.save(output);
      return output.toByteArray();
    }
  }

  /** 最後のページから参照できる画像などの名前。 */
  private static List<String> xObjectNames(byte[] pdf) throws IOException {
    try (PDDocument document = Loader.loadPDF(pdf)) {
      PDPage page = document.getPage(document.getNumberOfPages() - 1);
      List<String> names = new ArrayList<>();
      if (page.getResources() != null) {
        page.getResources().getXObjectNames().forEach(name -> names.add(name.getName()));
      }
      return names;
    }
  }
}
