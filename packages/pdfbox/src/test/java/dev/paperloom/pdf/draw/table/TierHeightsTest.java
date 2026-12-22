package dev.paperloom.pdf.draw.table;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 2段の明細で、上下2段をつないだセル（rowspan="2"）の余った高さの割り振り。期待値は Chrome の表
 * （border-collapse・vertical-align: top）で測った、上段と下段の tr の高さ（2026-12-06）。
 */
class TierHeightsTest {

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
    TierHeights heights = TierHeights.distribute(upper, lower, spanning);
    assertEquals(expectedUpper, heights.upperPx(), 1e-9);
    assertEquals(expectedLower, heights.lowerPx(), 1e-9);
  }
}
