package dev.paperloom.print;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 送る文書。 */
class PrintDocumentTest {

  private static final byte[] DATA = {1, 2, 3};

  @Test
  void pdfは形式がapplication_pdf() {
    PrintDocument document = PrintDocument.pdf(DATA);
    assertEquals("application/pdf", document.format());
    assertEquals("application/pdf", PrintDocument.FORMAT_PDF);
  }

  @Test
  void 中身は写さずそのまま持つ() {
    assertSame(DATA, PrintDocument.of(DATA, PrintDocument.FORMAT_RAW).data());
    assertEquals("application/octet-stream", PrintDocument.FORMAT_RAW);
  }

  @Test
  void 空の中身は断る() {
    assertThrows(IllegalArgumentException.class, () -> PrintDocument.pdf(new byte[0]));
    assertThrows(IllegalArgumentException.class, () -> PrintDocument.pdf(null));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"", "pdf", "application", "application/", "/pdf", "application/pdf; charset=utf-8", "text/plain\r\nX: y", "a b/c"})
  void MIMEタイプの形でない形式は断る(String format) {
    assertThrows(IllegalArgumentException.class, () -> PrintDocument.of(DATA, format));
  }

  @Test
  void nullの形式は断る() {
    assertThrows(IllegalArgumentException.class, () -> PrintDocument.of(DATA, null));
  }

  @ParameterizedTest
  @ValueSource(strings = {"image/pwg-raster", "image/urf", "application/vnd.hp-PCL", "text/plain"})
  void 一般的な形式は受け付ける(String format) {
    assertEquals(format, PrintDocument.of(DATA, format).format());
  }
}
