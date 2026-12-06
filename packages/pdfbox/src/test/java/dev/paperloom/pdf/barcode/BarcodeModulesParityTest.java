package dev.paperloom.pdf.barcode;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.json.JsonObject;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * バーコードのモジュールの数（moduleMm で描く大きさの元）。入力と期待値は test/parity/barcode-modules.json で、
 * core のテストも同じファイルを読む。
 */
class BarcodeModulesParityTest {

  static Stream<Arguments> cases() {
    return ParityCases.read("barcode-modules.json").objects("cases").stream()
        .map(item -> Arguments.of(Named.of(item.string("symbology"), item)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void coreと同じモジュールの数(JsonObject item) {
    Barcode barcode = Barcodes.encode(item.string("symbology"), item.string("value"), "M");
    assertEquals(
        List.of((int) item.number("widthModules"), (int) item.number("heightModules")),
        List.of(barcode.widthModules(), barcode.heightModules()));
  }
}
