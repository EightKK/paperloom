package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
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

  /** テストで使うリポジトリの中の場所。 */
  static final class TestPaths {

    private TestPaths() {}

    /** リポジトリの最上位。surefire は packages/pdfbox を作業フォルダにして動く。 */
    static Path root() {
      return Path.of(System.getProperty("basedir", ".")).toAbsolutePath().resolve("../..").normalize();
    }

    /** 作例の帳票定義と印字データのフォルダ。 */
    static Path samples() {
      return root().resolve("examples/business-app/forms");
    }

    /** 書体のフォルダ。PAPERLOOM_FONTS がなければ null（PDF にする確認をしない）。 */
    static Path fonts() {
      String value = System.getenv("PAPERLOOM_FONTS");
      if (value == null || value.isBlank()) {
        return null;
      }
      Path fonts = Path.of(value);
      return Files.isDirectory(fonts) ? fonts : null;
    }
  }
}
