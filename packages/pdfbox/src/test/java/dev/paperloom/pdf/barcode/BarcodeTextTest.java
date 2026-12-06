package dev.paperloom.pdf.barcode;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 対になっていないサロゲート（文字の片割れ）のある値。QR コード・DataMatrix・PDF417 は、値の UTF-8 を
 * String.getBytes で作っていたので、片割れを黙って「?」に置き換え、元と違う値のバーコードを描いていた。
 */
class BarcodeTextTest {

  @ParameterizedTest
  @CsvSource({"qrcode, high", "qrcode, low", "datamatrix, high", "datamatrix, low", "pdf417, high", "pdf417, low", "code128, high"})
  void 文字の片割れのある値はバーコードにしない(String symbology, String half) {
    String value = "AB" + ("high".equals(half) ? "\uD842" : "\uDFB7") + "C";
    BarcodeException error = assertThrows(BarcodeException.class, () -> Barcodes.encode(symbology, value, "M"));
    assertEquals(BarcodeText.LONE_SURROGATE_MESSAGE, error.getMessage());
  }

  @ParameterizedTest
  @ValueSource(strings = {"qrcode", "datamatrix", "pdf417"})
  void 対になったサロゲートはバーコードにする(String symbology) {
    assertDoesNotThrow(() -> Barcodes.encode(symbology, "𠮷野家", "M"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"qrcode", "datamatrix", "pdf417"})
  void 値の終わりの片割れも断る(String symbology) {
    assertThrows(BarcodeException.class, () -> BarcodeText.utf8("A\uD842"));
    assertThrows(BarcodeException.class, () -> Barcodes.encode(symbology, "A\uD842", "M"));
  }
}
