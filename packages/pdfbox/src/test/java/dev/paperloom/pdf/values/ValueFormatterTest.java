package dev.paperloom.pdf.values;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.json.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 数値と日付の書式。入力と期待値は test/parity/number-format.json・date-format.json で、core のテストも同じファイルを読む。
 */
class ValueFormatterTest {

  static Stream<Arguments> numberCases() {
    return ParityCases.read("number-format.json").objects("cases").stream()
        .map(
            item -> {
              Object value = item.raw("value");
              return Arguments.of(Named.of(value + " → " + item.string("expected"), value), item.object("format"), item.string("expected"));
            });
  }

  /** 日付の書式。入力と期待値は test/parity/date-format.json。 */
  static Stream<Arguments> dateCases() {
    return ParityCases.read("date-format.json").objects("cases").stream()
        .map(
            item ->
                Arguments.of(
                    Named.of(
                        item.string("value") + " " + item.object("format").string("pattern") + " → " + item.string("expected"),
                        item.raw("value")),
                    item.object("format"),
                    item.string("expected")));
  }

  @ParameterizedTest
  @MethodSource({"numberCases", "dateCases"})
  void coreと同じ表示にする(Object value, JsonObject format, String expected) {
    Map<String, Object> options = new LinkedHashMap<>();
    options.put("format", format.asMap());
    assertEquals(expected, ValueFormatter.format(value, JsonObject.of(options), Map.of()));
  }
}
