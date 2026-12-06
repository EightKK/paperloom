package dev.paperloom.pdf.values;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.json.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 表の行の書式（rowStyles）の選び方。入力と期待値は test/parity/row-style.json で、core のテストも同じファイルを読む。 */
class RowStylesTest {

  private static final JsonObject PARITY = ParityCases.read("row-style.json");

  static Stream<Arguments> cases() {
    return PARITY.objects("cases").stream()
        .map(item -> Arguments.of(Named.of(item.string("name"), item.entries("row")), item.raw("expected")));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void coreと同じ書式を選ぶ(Map<String, Object> row, Object expected) {
    List<JsonObject> styles = PARITY.objects("rowStyles");
    JsonObject style = RowStyles.find(styles, row);
    Object index = style == null ? null : (long) styles.indexOf(style);
    assertEquals(expected == null ? null : ((Number) expected).longValue(), index);
  }
}
