package dev.paperloom.pdf.draw.table;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import dev.paperloom.pdf.draw.table.SpannedRowHeights.SpannedCell;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 上下の段をつないだセル（rowspan）の余った高さの割り振り。期待値は Chrome の表
 * （border-collapse・vertical-align: top）で測った、上段と下段の tr の高さ（2026-12-06）。
 */
class SpannedRowHeightsTest {

  @ParameterizedTest(name = "上段 {0}・下段 {1}・つないだセル {2} → {3} / {4}")
  @CsvSource({
    // 罫線なし、余白 4px、1行 24px。上段1行・下段1行、つないだセル4行。
    "32, 32, 104, 52, 52",
    // 上段2行・下段1行、つないだセル5行。比で割り振り、上段は 1/64px に切り捨てる。
    "56, 32, 128, 81.453125, 46.546875",
    // 上段1行・下段3行、つないだセル6行。
    "32, 80, 152, 43.421875, 108.578125",
    // 上段が空（余白だけ）。
    "8, 32, 104, 20.796875, 83.203125",
    // 罫線 1px（セルに入るのは上下 0.5px ずつ）。
    "57, 33, 129, 81.6875, 47.3125",
    // 罫線 3px、上段が空。
    "11, 35, 107, 25.578125, 81.421875",
    // つないだセルが低いときは、そのまま。
    "57, 57, 114, 57, 57",
    // 余白 0・罫線なし。上段と下段がどちらも空なら、全部を下段に足す。
    "0, 0, 48, 0, 48",
    // 片方だけが空なら、空でないほうに足す。
    "0, 24, 72, 0, 72",
    "24, 0, 72, 72, 0"
  })
  void Chromeと同じ高さに割り振る(double upper, double lower, double spanning, double expectedUpper, double expectedLower) {
    double[] heights =
        SpannedRowHeights.distribute(new double[] {upper, lower}, List.of(new SpannedCell(0, 2, spanning)));
    assertArrayEquals(new double[] {expectedUpper, expectedLower}, heights, 1e-9);
  }

  /** 何段かの見出しのように、範囲の違うセルが重なるとき。期待値は Chrome の表で測った tr の高さ（2026-12-26）。 */
  static Stream<Arguments> multipleSpans() {
    return Stream.of(
        Arguments.of(
            "3段、左の列は全段をつなぐ",
            new double[] {30, 30, 30},
            List.of(new SpannedCell(0, 3, 150), new SpannedCell(1, 3, 40)),
            new double[] {30, 90, 30}),
        Arguments.of(
            "3段、上の見出しの下に、2段をつなぐ列だけが続く",
            new double[] {30, 0, 30},
            List.of(new SpannedCell(1, 3, 75), new SpannedCell(0, 2, 40)),
            new double[] {30, 18.75, 56.25}),
        Arguments.of(
            "4段、入れ子の内側から割り振る",
            new double[] {30, 30, 24, 24},
            List.of(new SpannedCell(0, 4, 200), new SpannedCell(1, 4, 120)),
            new double[] {30, 96.140625, 36.921875, 36.9375}),
        Arguments.of(
            "2段目から始まるつないだセルが2つある",
            new double[] {20, 0, 0, 20},
            List.of(new SpannedCell(0, 4, 200.5), new SpannedCell(1, 3, 50), new SpannedCell(2, 4, 61.25)),
            new double[] {20, 55.25, 105.25, 20}),
        Arguments.of(
            "2段目に、つながないセルがない",
            new double[] {30, 0, 0},
            List.of(new SpannedCell(1, 3, 70), new SpannedCell(0, 3, 160)),
            new double[] {30, 60, 70}));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("multipleSpans")
  void 範囲の違うセルもChromeと同じ高さに割り振る(String name, double[] rows, List<SpannedCell> cells, double[] expected) {
    assertArrayEquals(expected, SpannedRowHeights.distribute(rows, cells), 1e-9);
  }
}
