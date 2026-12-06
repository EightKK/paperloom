package dev.paperloom.pdf.barcode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.paperloom.pdf.ParityCases;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * バーコードにできない値の理由が、core（findBarcodeProblem）と同じ文言になる。期待する文言は
 * test/parity/barcode-messages.json で、core のテストも同じファイルを読む。
 */
class BarcodeMessagesParityTest {

  static Stream<Arguments> cases() {
    return ParityCases.read("barcode-messages.json").objects("cases").stream()
        .map(
            item ->
                Arguments.of(
                    Named.of(item.string("symbology") + " " + item.string("value"), item.string("symbology")),
                    item.string("value"),
                    item.string("message")));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void coreと同じ理由で断る(String symbology, String value, String message) {
    BarcodeException error = assertThrows(BarcodeException.class, () -> Barcodes.encode(symbology, value, "M"));
    assertEquals(message, error.getMessage());
  }
}
