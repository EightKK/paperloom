package dev.paperloom.pdf;

import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import java.nio.file.Path;

/**
 * core（TypeScript）のテストと共有する入力と期待値（リポジトリ最上位の test/parity）。
 * 両方の実装が同じファイルで確かめるので、片方だけを直すともう片方のテストが失敗する。
 */
public final class ParityCases {

  private ParityCases() {}

  /** test/parity のファイルを読む。 */
  public static JsonObject read(String name) {
    return JsonObject.of(Json.read(LibraryCheckTest.TestPaths.root().resolve("test/parity").resolve(name)));
  }

  /** test/parity のフォルダ。 */
  public static Path directory() {
    return LibraryCheckTest.TestPaths.root().resolve("test/parity");
  }
}
