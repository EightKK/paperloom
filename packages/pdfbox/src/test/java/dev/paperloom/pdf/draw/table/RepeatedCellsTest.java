package dev.paperloom.pdf.draw.table;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.json.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** fixedTable の列の hideRepeated。入力と期待値は test/parity/hide-repeated.json で、core のテストも同じファイルを読む。 */
class RepeatedCellsTest {

  /** セルの段の文字。横に結合したセルの範囲に入る列（null）は、そのまま null にする。 */
  private static List<String> partsOf(Object cell) {
    if (cell == null) {
      return null;
    }
    return cell instanceof List<?> parts ? parts.stream().map(String::valueOf).toList() : List.of(String.valueOf(cell));
  }

  static Stream<Arguments> cases() {
    return ParityCases.read("hide-repeated.json").objects("cases").stream()
        .map(item -> Arguments.of(Named.of(item.string("name"), item)));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void coreと同じセルを隠す(JsonObject item) {
    List<Object> flagList = item.list("hideRepeated");
    boolean[] flags = new boolean[flagList.size()];
    for (int index = 0; index < flags.length; index++) {
      flags[index] = Boolean.TRUE.equals(flagList.get(index));
    }
    // セルは文字か、下段のある列なら [上段, 下段]。
    List<List<List<String>>> rows = new ArrayList<>();
    for (Object row : item.list("rows")) {
      rows.add(
          ((List<?>) row).stream()
              .map(RepeatedCellsTest::partsOf)
              .toList());
    }
    List<List<Boolean>> actual = new ArrayList<>();
    for (boolean[] row : RepeatedCells.find(flags, rows)) {
      List<Boolean> cells = new ArrayList<>();
      for (boolean hidden : row) {
        cells.add(hidden);
      }
      actual.add(cells);
    }
    assertEquals(item.list("hidden"), actual);
  }
}
