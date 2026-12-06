package dev.paperloom.pdf.values;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.json.JsonObject;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 書式を付けない数値の文字（JavaScript の String(number) と同じ）。入力と期待値は test/parity/number-text.json で、
 * core のテスト（number-text-parity.test.ts）も同じファイルを読む。数値は JSON を読み込んだままの型
 * （Integer・Long・BigInteger・Double）で渡す。
 */
class NumberTextParityTest {

  static Stream<Arguments> cases() {
    return ParityCases.read("number-text.json").objects("cases").stream()
        .map(item -> Arguments.of(Named.of(item.string("text"), item)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void coreと同じ文字にする(JsonObject item) {
    assertEquals(item.string("text"), ScalarValues.toJsString(item.raw("number")));
  }
}
