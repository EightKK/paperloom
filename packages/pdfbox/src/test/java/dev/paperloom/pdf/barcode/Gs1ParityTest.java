package dev.paperloom.pdf.barcode;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.json.JsonObject;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * GS1 の AI で書いた値を、ブラウザ（bwip-js）と同じように受け付ける・断ることを確かめる。
 * 入力と期待値は test/parity/gs1.json で、core のテスト（gs1-parity.test.ts）が bwip-js の判定と合うことを確かめている。
 */
class Gs1ParityTest {

  private static final List<String> SYMBOLOGIES = List.of("gs1-128", "gs1-datamatrix");

  static Stream<Arguments> cases() {
    List<JsonObject> cases = ParityCases.read("gs1.json").objects("cases");
    return SYMBOLOGIES.stream()
        .flatMap(symbology -> cases.stream()
            .map(item -> Arguments.of(symbology, Named.of(item.string("value"), item.string("value")), isValid(item, symbology))));
  }

  @ParameterizedTest(name = "{0} {1}")
  @MethodSource("cases")
  void bwipJsと同じ値を受け付ける(String symbology, String value, boolean valid) {
    if (valid) {
      assertDoesNotThrow(() -> Barcodes.encode(symbology, value, "M"));
    } else {
      assertThrows(BarcodeException.class, () -> Barcodes.encode(symbology, value, "M"));
    }
  }

  /** valid は両方の種類での結果か、種類ごとの結果。 */
  private static boolean isValid(JsonObject item, String symbology) {
    Object valid = item.raw("valid");
    Object result = valid instanceof Boolean ? valid : JsonObject.of(valid).raw(symbology);
    if (result instanceof Boolean flag) {
      return flag;
    }
    throw new IllegalArgumentException("gs1.json の valid に " + symbology + " の結果がありません: " + item);
  }
}
