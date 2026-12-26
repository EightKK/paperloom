package dev.paperloom.pdf.draw.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 流し込みの帳票の、1ページに並べられる高さ。期待値は、高さの決まった箱を Chrome で印刷し、1ページに入る最大の高さを
 * 測った値。
 */
class FlowPageAreaTest {

  @ParameterizedTest(name = "高さ {0}mm・余白 {1}mm")
  @CsvSource({
    "210, 10, 719",
    "297, 15, 1010",
    "210, 12, 704",
    "210, 3, 772",
    "97, 10, 292",
    // 整数の px のすぐ上。1/64 px の丸めで、余白がなければ切り上がらない。
    "69.0567, 0, 261",
    "69.0602, 0, 262",
    "89.0567, 10, 262"
  })
  void Chromeで測った高さと同じ(double heightMm, double marginMm, double expectedPx) {
    assertEquals(expectedPx, FlowDrawer.pageAreaHeightPx(heightMm, marginMm));
  }
}
