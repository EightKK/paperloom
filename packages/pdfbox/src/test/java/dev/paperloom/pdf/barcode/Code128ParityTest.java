package dev.paperloom.pdf.barcode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import dev.paperloom.pdf.ParityCases;
import java.time.Duration;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Code 128 と GS1-128 のバーが bwip-js と同じになる。期待するバーは test/parity/code128.json で、core のテストが
 * bwip-js の出力と同じであることを確かめている。FNC1 の前後に数字が続く GS1-128 で、コードセットの切り替えが
 * 終わらなくなった不具合（メモリ不足で落ちる）も含む。
 */
class Code128ParityTest {

  /** 符号化が終わらないときに、テストの処理ごと落とさずに失敗にする時間。 */
  private static final Duration LIMIT = Duration.ofSeconds(5);

  static Stream<Arguments> cases() {
    return ParityCases.read("code128.json").objects("cases").stream()
        .map(
            item ->
                Arguments.of(
                    Named.of(item.string("symbology") + " " + item.string("value"), item.string("symbology")),
                    item.string("value"),
                    item.string("bars")));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void bwipjsと同じバーにする(String symbology, String value, String bars) {
    String actual = assertTimeoutPreemptively(LIMIT, () -> BarcodeTexts.bars(Barcodes.encode(symbology, value, "M")));
    assertEquals(bars, actual);
  }
}
