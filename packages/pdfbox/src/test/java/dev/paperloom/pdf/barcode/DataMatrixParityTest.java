package dev.paperloom.pdf.barcode;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.json.JsonObject;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * DataMatrix の図柄。入力と期待値は test/parity/datamatrix.json で、core のテスト（datamatrix-parity.test.ts）も
 * 同じファイルを読み、core が描く SVG の図柄と比べる。
 */
class DataMatrixParityTest {

  static Stream<Arguments> cases() {
    return ParityCases.read("datamatrix.json").objects("cases").stream()
        .map(item -> Arguments.of(Named.of(item.string("name"), item)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void coreと同じ図柄にする(JsonObject item) {
    Barcode barcode = Barcodes.encode("datamatrix", item.string("value"), "M");
    String expected = item.list("rows").stream().map(row -> row + "/").collect(Collectors.joining());
    assertEquals(expected, BarcodeTexts.modules(barcode));
  }
}
