package dev.paperloom.pdf;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;

/**
 * フォルダから画像を読む関数（{@link PaperloomPdf.Builder#assetDirectory}）。src はフォルダからの相対パス。
 * フォルダの外を指す src（.. で上にたどるものなど）と、ないファイル・読めないファイルは null（画像なし）にする。
 */
final class AssetDirectory implements Function<String, byte[]> {

  private final Path root;

  AssetDirectory(Path directory) {
    this.root = directory.toAbsolutePath().normalize();
  }

  @Override
  public byte[] apply(String src) {
    Path file = root.resolve(src).normalize();
    if (!file.startsWith(root) || !Files.isRegularFile(file)) {
      return null;
    }
    try {
      return Files.readAllBytes(file);
    } catch (IOException error) {
      return null;
    }
  }
}
