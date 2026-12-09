package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * コマンドライン（RenderCommand）の終了コードと、書き出すファイル。帳票を描くテストは、書体のフォルダ
 * （PAPERLOOM_FONTS）があるときだけ動かす。
 */
class RenderCommandTest {

  /** 品名を文字で描くだけの 50×30mm の帳票。 */
  static final String LABEL =
      """
      {"formatVersion":1,"id":"label","version":1,"title":"ラベル",
       "paper":{"widthMm":50,"heightMm":30,"marginMm":0},"pagination":{"mode":"single"},
       "inputs":{"values":{"name":{"type":"string","required":true}}},
       "body":{"type":"box","children":[
         {"type":"text","field":"name","xMm":2,"yMm":2,"widthMm":46,"heightMm":6}]}}
      """;

  @TempDir Path directory;

  @Test
  void 書体のフォルダがなければ使い方を出して終了コード_2() throws IOException {
    Result result = run("definition.json", "data.json", "out.pdf");
    assertEquals(2, result.exitCode());
    assertTrue(result.err().contains("使い方"), result.err());
  }

  @Test
  void 印字データにエラーがあれば終了コード_1_でPDFを作らない() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", LABEL);
    write("data.json", "[{\"values\":{}}]");
    Result result = run("definition.json", "data.json", "out.pdf", "--fonts", fonts.toString());
    assertEquals(1, result.exitCode());
    assertTrue(result.err().contains("data.missing_required"), result.err());
    assertFalse(Files.exists(directory.resolve("out.pdf")));
  }

  @Test
  void 描けたら終了コード_0_でPDFを書き出す() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", LABEL);
    write("data.json", "[{\"values\":{\"name\":\"A\"}},{\"values\":{\"name\":\"B\"}}]");
    Result result = run("definition.json", "data.json", "out.pdf", "--fonts", fonts.toString());
    assertEquals(0, result.exitCode(), result.err());
    assertEquals(2, pageCount(directory.resolve("out.pdf")));
  }

  @Test
  void split_は件数ずつ番号を付けたファイルに分ける() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", LABEL);
    write("data.json", "[{\"values\":{\"name\":\"A\"}},{\"values\":{\"name\":\"B\"}},{\"values\":{\"name\":\"C\"}}]");
    Result result = run("definition.json", "data.json", "out.pdf", "--fonts", fonts.toString(), "--split", "2");
    assertEquals(0, result.exitCode(), result.err());
    assertEquals(List.of("out-001.pdf", "out-002.pdf"), pdfFiles());
    assertEquals(2, pageCount(directory.resolve("out-001.pdf")));
    assertEquals(1, pageCount(directory.resolve("out-002.pdf")));
  }

  /** 終了コードと、標準エラーに出した文。 */
  record Result(int exitCode, String err) {}

  /** 引数のうちファイルの名前（.json・.pdf で終わるもの）は、テストのフォルダの中の場所にして動かす。 */
  Result run(String... arguments) throws IOException {
    List<String> resolved = new ArrayList<>();
    for (String argument : arguments) {
      boolean isFile = argument.endsWith(".json") || argument.endsWith(".pdf");
      resolved.add(isFile ? directory.resolve(argument).toString() : argument);
    }
    ByteArrayOutputStream err = new ByteArrayOutputStream();
    int exitCode;
    try (PrintStream stream = new PrintStream(err, true, StandardCharsets.UTF_8)) {
      exitCode = RenderCommand.run(resolved.toArray(String[]::new), stream);
    }
    return new Result(exitCode, err.toString(StandardCharsets.UTF_8));
  }

  void write(String name, String content) throws IOException {
    Files.writeString(directory.resolve(name), content, StandardCharsets.UTF_8);
  }

  /** テストのフォルダの PDF の名前（名前の順）。 */
  List<String> pdfFiles() throws IOException {
    try (Stream<Path> files = Files.list(directory)) {
      return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".pdf")).sorted().toList();
    }
  }

  static int pageCount(Path pdf) throws IOException {
    try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
      return document.getNumberOfPages();
    }
  }

  static Path fontsOrSkip() {
    Path fonts = TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    return fonts;
  }
}
