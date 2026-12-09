package dev.paperloom.pdf;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
   * 前の実行で書き出した番号付きのファイル（番号の順）。--split は 001 から番号を続けて書き出すので、001 から番号が
   * 途切れるまでのファイルだけを、前の実行の残りとみなす。出力-2025.pdf のように番号付きに見えても 001 から
   * 続いていないファイルは、このコマンドが作ったと言えないので、知らせも消しもしない（手で置いたファイルを
   * --replace で消さないため）。フォルダは数えない。出力のフォルダがなければ空（書き出すときにエラーになる）。
   */
  List<Path> existing() {
    List<Path> found = new ArrayList<>();
    for (int number = 1; Files.isRegularFile(numbered(number)); number++) {
      found.add(numbered(number));
    }
    return found;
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
