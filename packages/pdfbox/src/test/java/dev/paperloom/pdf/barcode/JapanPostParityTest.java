package dev.paperloom.pdf.barcode;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.json.JsonObject;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 郵便のカスタマバーコード（japanpost）の67本のバーの形。入力と期待値は test/parity/japanpost.json で、
 * core のテスト（japanpost-parity.test.ts）も同じファイルを読み、core が描く SVG のバーの形と比べる。
 * F は上下に伸びるバー、A は上だけ、D は下だけ、T はタイミングバー。
 */
class JapanPostParityTest {

  static Stream<Arguments> cases() {
    return ParityCases.read("japanpost.json").objects("cases").stream()
        .map(item -> Arguments.of(Named.of(item.string("value"), item)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void coreと同じバーの形にする(JsonObject item) {
    Barcode barcode = Barcodes.encode("japanpost", item.string("value"), "M");
    assertEquals(item.string("bars"), BarcodeTexts.states(barcode));
  }
}
