package dev.paperloom.pdf;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.text.FontLibrary;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 印字データを決まった件数ずつ別の PDF に書き出す（{@link PaperloomPdf#renderEach}）。検証は呼ぶ側が済ませておく。
 *
 * <p>strict なら、書き出す前に分けた PDF ごとに描いて確かめ、どれかの件が描けなければどの出力先も開かない。
 * 書き出した後で後の件が描けないと分かって止まると、前の件のファイルだけが残り、一括の印刷で一部だけが出るため。
 */
final class SplitWriter {

  /**
   * 分けた PDF 1つ分。
   *
   * @param fileIndex 何番目の PDF か（0 から）
   * @param start 最初の件が、分ける前の一覧の何件目か（0 から）
   * @param records この PDF に入る印字データ
   * @param labelSkip ラベル用紙の使用済みの面の数（最初の PDF だけ）
   */
  private record Chunk(int fileIndex, int start, List<FormData> records, int labelSkip) {}

  private final FontLibrary fonts;
  private final Function<String, byte[]> assets;

  SplitWriter(FontLibrary fonts, Function<String, byte[]> assets) {
    this.fonts = fonts;
    this.assets = assets;
  }

  /**
   * @throws RenderException strict で、どれかの件に描けない部品があったとき（どの出力先も開かない）
   * @throws IllegalArgumentException つなぐ PDF が読めないとき（どの出力先も開かない）
   */
  void write(FormDefinition definition, List<FormData> records, int recordsPerFile, RenderOptions options, PdfSink sink) {
    checkAppendedPdfs(options);
    List<Chunk> chunks = chunksOf(records, recordsPerFile, options.labelSkip());
    Consumer<RenderIssue> listener = options.renderIssueListener();
    if (options.strict()) {
      check(definition, chunks, options);
      // 問題は確かめるときに渡した。同じ問題を書き出すときにもう一度渡さない。
      listener = issue -> {};
    }
    for (Chunk chunk : chunks) {
      try (OutputStream output = sink.open(chunk.fileIndex(), chunk.records())) {
        DocumentWriter.write(
            List.of(jobOf(definition, chunk)),
            fonts,
            assets,
            options,
            definition.title(),
            new RenderIssues(listener, chunk.start()),
            output);
      } catch (IOException error) {
        throw new UncheckedIOException("PDF を書き出せません", error);
      }
    }
  }

  /** つなぐ PDF が読めないと分かるのが出力先を開いた後だと、空のファイルが残る。書き出す前に確かめる。 */
  private static void checkAppendedPdfs(RenderOptions options) {
    try {
      PdfAppender.check(options.appendedPdfs());
    } catch (IOException error) {
      throw new UncheckedIOException("つなぐ PDF を読めません", error);
    }
  }

  private void check(FormDefinition definition, List<Chunk> chunks, RenderOptions options) {
    List<RenderIssue> found = new ArrayList<>();
    for (Chunk chunk : chunks) {
      RenderIssues issues = new RenderIssues(options.renderIssueListener(), chunk.start());
      DocumentWriter.check(List.of(jobOf(definition, chunk)), fonts, assets, options, issues);
      found.addAll(issues.all());
    }
    if (found.stream().anyMatch(RenderIssue::isError)) {
      throw new RenderException(found);
    }
  }

  private static FormJob jobOf(FormDefinition definition, Chunk chunk) {
    return new FormJob(definition, chunk.records(), chunk.labelSkip());
  }

  private static List<Chunk> chunksOf(List<FormData> records, int recordsPerFile, int labelSkip) {
    List<Chunk> chunks = new ArrayList<>();
    for (int start = 0, file = 0; start < records.size(); start += recordsPerFile, file++) {
      List<FormData> chunk = records.subList(start, Math.min(records.size(), start + recordsPerFile));
      chunks.add(new Chunk(file, start, chunk, file == 0 ? labelSkip : 0));
    }
    return chunks;
  }
}
