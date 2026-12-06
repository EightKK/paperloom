package dev.paperloom.pdf;

import java.nio.file.Files;
import java.nio.file.Path;

/** テストで使うリポジトリの中の場所と、書体のフォルダ。 */
public final class TestPaths {

  private TestPaths() {}

  /** リポジトリの最上位。surefire は packages/pdfbox を作業フォルダにして動く。 */
  public static Path root() {
    return Path.of(System.getProperty("basedir", ".")).toAbsolutePath().resolve("../..").normalize();
  }

  /** 作例の帳票定義と印字データのフォルダ。 */
  public static Path samples() {
    return root().resolve("examples/business-app/forms");
  }

  /** 書体のフォルダ（環境変数 PAPERLOOM_FONTS）。なければ null（書体の要るテストは飛ばす）。 */
  public static Path fonts() {
    String value = System.getenv("PAPERLOOM_FONTS");
    if (value == null || value.isBlank()) {
      return null;
    }
    Path fonts = Path.of(value);
    return Files.isDirectory(fonts) ? fonts : null;
  }
}
