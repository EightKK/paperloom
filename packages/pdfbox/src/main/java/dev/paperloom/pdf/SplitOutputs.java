package dev.paperloom.pdf;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * コマンドラインの --split で書き出すファイル（出力.pdf → 出力-001.pdf・出力-002.pdf …）。
 *
 * <p>前の実行で作った番号付きのファイルが残っていると、件数が減ったときに前の 003 などが今回の分と並んで残り、
 * どれが今回の分か区別できない（フォルダごと印刷すると前の分まで出る）。そこで書き出す前に残りを探す。
 * 消すのは --replace を付けたときだけにする（黙って消すと、手で置いた同じ名前のファイルまで消してしまう）。
 */
final class SplitOutputs {

  private final Path output;
  private final String stem;
  private final String extension;
  private boolean cleared;

  /** @param output コマンドラインで指定した出力のファイル（出力.pdf） */
  SplitOutputs(Path output) {
    this.output = output;
    String name = output.getFileName().toString();
    int dot = name.lastIndexOf('.');
    stem = dot < 0 ? name : name.substring(0, dot);
    extension = dot < 0 ? ".pdf" : name.substring(dot);
  }

  /** number 番目（1 から）のファイル。出力.pdf → 出力-001.pdf（1000 番目からは 4 桁）。 */
  Path numbered(int number) {
    return output.resolveSibling(String.format(Locale.ROOT, "%s-%03d%s", stem, number, extension));
  }

  /**
   * 出力のフォルダに残っている番号付きのファイル（名前の順）。番号は 3 桁以上の数字。
   * 出力のフォルダがなければ空（書き出すときに、フォルダがないエラーになる）。
   */
  List<Path> existing() throws IOException {
    Path folder = output.toAbsolutePath().getParent();
    if (folder == null || !Files.isDirectory(folder)) {
      return List.of();
    }
    // 名前の記号（「.」「(」など）は、そのままの文字として比べる。
    Pattern numbered = Pattern.compile(Pattern.quote(stem) + "-[0-9]{3,}" + Pattern.quote(extension));
    try (Stream<Path> files = Files.list(folder)) {
      return files
          .filter(file -> numbered.matcher(file.getFileName().toString()).matches())
          .filter(file -> !Files.isDirectory(file))
          .map(file -> output.resolveSibling(file.getFileName().toString()))
          .sorted()
          .toList();
    }
  }

  /**
   * number 番目のファイルを開く（{@link PdfSink}）。replace なら、最初に開く前に残っている番号付きのファイルを消す。
   * 開くときまで消さないので、strict で描けない部品があって1つも開かなかったときは、前のファイルがそのまま残る。
   */
  OutputStream open(int number, boolean replace) throws IOException {
    if (replace && !cleared) {
      for (Path file : existing()) {
        Files.deleteIfExists(file);
      }
      cleared = true;
    }
    return Files.newOutputStream(numbered(number));
  }
}
