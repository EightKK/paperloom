package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * mvn test で LibraryCheck を動かす。書体のフォルダ（環境変数 PAPERLOOM_FONTS）があれば、作例を PDF にする確認もする。
 */
class LibraryCheckTest {

  @Test
  void ライブラリの確認がすべて通る() throws Exception {
    assertEquals(List.of(), LibraryCheck.run(TestPaths.fonts(), TestPaths.samples()));
  }
}
