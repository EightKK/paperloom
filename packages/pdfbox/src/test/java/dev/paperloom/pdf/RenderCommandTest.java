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

  static final String THREE_RECORDS =
      "[{\"values\":{\"name\":\"A\"}},{\"values\":{\"name\":\"B\"}},{\"values\":{\"name\":\"C\"}}]";

  /** 出力（out.pdf）の --split の番号付きファイルではないもの。名前・番号の桁・拡張子のどれかが違う。 */
  static final List<String> UNRELATED_FILES =
      List.of(
          "out.pdf", "out-01.pdf", "out-2025.pdf", "other-001.pdf", "out-001.txt", "out-001.pdf.bak", "out-abc.pdf");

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

  @Test
  void split_の出力先に前の番号付きファイルが残っていれば_書体を読む前に終了コード_2_で一覧を出して何も書かない()
      throws IOException {
    write("definition.json", LABEL);
    write("data.json", THREE_RECORDS);
    write("out-001.pdf", "前の実行");
    write("out-002.pdf", "前の実行");
    writeUnrelatedFiles();
    // 書体のフォルダはない。残りを見つけたら、書体を読む前に止める。
    Result result =
        run("definition.json", "data.json", "out.pdf", "--fonts", directory.resolve("no-fonts").toString(), "--split", "2");
    assertEquals(2, result.exitCode(), result.err());
    assertTrue(result.err().contains(directory.resolve("out-001.pdf").toString()), result.err());
    assertTrue(result.err().contains(directory.resolve("out-002.pdf").toString()), result.err());
    assertTrue(result.err().contains("--replace"), result.err());
    for (String unrelated : UNRELATED_FILES) {
      assertFalse(result.err().contains(unrelated), result.err());
    }
    assertEquals("前の実行", Files.readString(directory.resolve("out-001.pdf")));
    assertEquals("前の実行", Files.readString(directory.resolve("out-002.pdf")));
  }

  @Test
  void replace_は残っている番号付きファイルだけを消してから書き出す() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", LABEL);
    write("data.json", THREE_RECORDS);
    write("out-001.pdf", "前の実行");
    write("out-002.pdf", "前の実行");
    write("out-003.pdf", "前の実行");
    writeUnrelatedFiles();
    Result result =
        run("definition.json", "data.json", "out.pdf", "--fonts", fonts.toString(), "--split", "2", "--replace");
    assertEquals(0, result.exitCode(), result.err());
    assertEquals(
        List.of("other-001.pdf", "out-001.pdf", "out-002.pdf", "out-01.pdf", "out-2025.pdf", "out-abc.pdf", "out.pdf"),
        pdfFiles());
    assertEquals(2, pageCount(directory.resolve("out-001.pdf")));
    assertEquals(1, pageCount(directory.resolve("out-002.pdf")));
    for (String unrelated : UNRELATED_FILES) {
      assertEquals("別のファイル", Files.readString(directory.resolve(unrelated)), unrelated);
    }
  }

  @Test
  void replace_と_strict_で描けない部品があれば前のファイルを消さない() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", RenderDiagnosticsTest.CODE128_LABEL);
    write("data.json", "[{\"values\":{\"code\":\"A-1\"}},{\"values\":{\"code\":\"あ\"}}]");
    write("out-001.pdf", "前の実行");
    write("out-003.pdf", "前の実行");
    Result result =
        run(
            "definition.json", "data.json", "out.pdf", "--fonts", fonts.toString(), "--split", "1", "--replace",
            "--strict");
    assertEquals(1, result.exitCode(), result.err());
    assertEquals(List.of("out-001.pdf", "out-003.pdf"), pdfFiles());
    assertEquals("前の実行", Files.readString(directory.resolve("out-001.pdf")));
  }

  @Test
  void replace_を_split_なしで使えば使い方の誤りで終了コード_2() throws IOException {
    write("out-001.pdf", "前の実行");
    Result result =
        run("definition.json", "data.json", "out.pdf", "--fonts", directory.resolve("no-fonts").toString(), "--replace");
    assertEquals(2, result.exitCode(), result.err());
    assertTrue(result.err().contains("使い方"), result.err());
    assertTrue(Files.exists(directory.resolve("out-001.pdf")));
  }

  @Test
  void 描けない部品は検証結果と同じ形で標準エラーに出し_既定では終了コード_0_でPDFを書き出す() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", RenderDiagnosticsTest.QR_LABEL);
    write("data.json", "[{\"values\":{\"lot\":\"LOT-123\"}}]");
    Result result = run("definition.json", "data.json", "out.pdf", "--fonts", fonts.toString());
    assertEquals(0, result.exitCode(), result.err());
    assertTrue(
        result.err()
            .contains(
                "エラー render.barcode_invalid /body/children/1 moduleMm 1 mm では枠に収まりません（必要な幅 21.0mm、枠の幅 10.0mm）"
                    + "（印字データ /0、PDF の 1 ページ目）"),
        result.err());
    assertEquals(1, pageCount(directory.resolve("out.pdf")));
  }

  @Test
  void strict_では描けない部品があれば終了コード_1_でPDFを作らない() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", RenderDiagnosticsTest.QR_LABEL);
    write("data.json", "[{\"values\":{\"lot\":\"LOT-123\"}}]");
    Result result = run("definition.json", "data.json", "out.pdf", "--fonts", fonts.toString(), "--strict");
    assertEquals(1, result.exitCode(), result.err());
    assertTrue(result.err().contains("render.barcode_invalid"), result.err());
    assertEquals(List.of(), pdfFiles());
  }

  @Test
  void strict_ではどの書体にもない文字があれば終了コード_1_でPDFを作らない() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", RenderDiagnosticsTest.CODE128_LABEL.replace("\"children\":[",
        "\"children\":[{\"type\":\"text\",\"text\":\"😀\",\"xMm\":2,\"yMm\":15,\"widthMm\":20,\"heightMm\":6},"));
    write("data.json", "[{\"values\":{\"code\":\"A-1\"}}]");
    Result strict = run("definition.json", "data.json", "out.pdf", "--fonts", fonts.toString(), "--strict");
    assertEquals(1, strict.exitCode(), strict.err());
    assertTrue(strict.err().contains("render.missing_glyph"), strict.err());
    assertEquals(List.of(), pdfFiles());
    // 画面で確かめるための PDF（--strict なし）は、知らせたうえで作る。
    Result preview = run("definition.json", "data.json", "out.pdf", "--fonts", fonts.toString());
    assertEquals(0, preview.exitCode(), preview.err());
    assertTrue(preview.err().contains("render.missing_glyph"), preview.err());
    assertEquals(1, pageCount(directory.resolve("out.pdf")));
  }

  @Test
  void strict_と_split_ではどの件が描けなくてもファイルを1つも作らない() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", RenderDiagnosticsTest.CODE128_LABEL);
    write("data.json", "[{\"values\":{\"code\":\"A-1\"}},{\"values\":{\"code\":\"B-2\"}},{\"values\":{\"code\":\"あ\"}}]");
    Result result =
        run("definition.json", "data.json", "out.pdf", "--fonts", fonts.toString(), "--split", "1", "--strict");
    assertEquals(1, result.exitCode(), result.err());
    assertTrue(result.err().contains("（印字データ /2、PDF の 1 ページ目）"), result.err());
    assertEquals(List.of(), pdfFiles());
  }

  @Test
  void strict_でも描けない部品がなければ終了コード_0_でPDFを書き出す() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", RenderDiagnosticsTest.CODE128_LABEL);
    write("data.json", "[{\"values\":{\"code\":\"A-1\"}}]");
    Result result = run("definition.json", "data.json", "out.pdf", "--fonts", fonts.toString(), "--strict");
    assertEquals(0, result.exitCode(), result.err());
    assertEquals("", result.err());
    assertEquals(1, pageCount(directory.resolve("out.pdf")));
  }

  @Test
  void printer_language_はPDFの代わりにラベルプリンタの言語のデータを書き出す() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", LABEL);
    write("data.json", "[{\"values\":{\"name\":\"A\"}},{\"values\":{\"name\":\"B\"}}]");
    Result result =
        run(
            "definition.json", "data.json", "out.zpl", "--fonts", fonts.toString(),
            "--printer-language", "zpl", "--dpi", "203", "--copies", "2");
    assertEquals(0, result.exitCode(), result.err());
    String zpl = Files.readString(directory.resolve("out.zpl"), StandardCharsets.US_ASCII);
    // 50×30mm を 203dpi（8 ドット/mm）で 400×240 ドット。2件で2枚、それぞれ2部。
    assertEquals(2, zpl.split("\\^PW400\n\\^LL240\n", -1).length - 1, zpl);
    assertEquals(2, zpl.split("\\^PQ2\n", -1).length - 1, zpl);

    result =
        run(
            "definition.json", "data.json", "out.sbpl", "--fonts", fonts.toString(),
            "--printer-language", "SBPL", "--dpi", "300");
    assertEquals(0, result.exitCode(), result.err());
    byte[] sbpl = Files.readAllBytes(directory.resolve("out.sbpl"));
    assertEquals(2, LabelPrinterDataTest.SbplReader.read(sbpl).size());
  }

  @Test
  void ラベルプリンタの言語で描けない大きさのページは終了コード_1_で何も書かない() throws IOException {
    Path fonts = fontsOrSkip();
    // 400mm は 600dpi で 9449 ドット。SBPL の 7992 ドットを超える。
    write("definition.json", LABEL.replace("\"widthMm\":50,\"heightMm\":30", "\"widthMm\":400,\"heightMm\":30"));
    write("data.json", "[{\"values\":{\"name\":\"A\"}}]");
    Result result =
        run(
            "definition.json", "data.json", "out.sbpl", "--fonts", fonts.toString(),
            "--printer-language", "sbpl", "--dpi", "600");
    assertEquals(1, result.exitCode(), result.err());
    assertTrue(result.err().contains("SBPL で描けません"), result.err());
    assertFalse(Files.exists(directory.resolve("out.sbpl")));
  }

  @Test
  void printer_language_の使い方の誤りは終了コード_2_で何も書かない() throws IOException {
    write("definition.json", LABEL);
    write("data.json", "[{\"values\":{\"name\":\"A\"}}]");
    List<List<String>> wrong =
        List.of(
            List.of("--printer-language", "zpl"),
            List.of("--dpi", "203"),
            List.of("--copies", "2"),
            List.of("--printer-language", "zpl", "--dpi", "50"),
            List.of("--printer-language", "zpl", "--dpi", "203", "--copies", "0"),
            List.of("--printer-language", "zpl", "--dpi", "203", "--split", "1"),
            List.of("--printer-language", "zpl", "--dpi", "203", "--pdfa"),
            List.of("--printer-language", "zpl", "--dpi", "203", "--no-print"),
            List.of("--printer-language", "tspl", "--dpi", "203"));
    for (List<String> options : wrong) {
      List<String> arguments = new ArrayList<>(List.of("definition.json", "data.json", "out.zpl", "--fonts", "fonts"));
      arguments.addAll(options);
      Result result = run(arguments.toArray(String[]::new));
      assertEquals(2, result.exitCode(), options + " " + result.err());
      assertFalse(Files.exists(directory.resolve("out.zpl")), options.toString());
    }
  }

  @Test
  void 値がない_数でない_範囲の外の指定は_終了コード_2_でその指定の名前を出す() throws IOException {
    write("definition.json", LABEL);
    write("data.json", THREE_RECORDS);
    List<List<String>> wrong =
        List.of(
            List.of("--split"),
            List.of("--split", "abc"),
            List.of("--split", "0"),
            List.of("--split", "-1"),
            List.of("--label-skip", "x"),
            List.of("--dpi", "99999999999"),
            List.of("--copies", "1.5"),
            List.of("--offset", "1"),
            List.of("--offset", "1,2,3"),
            List.of("--offset", "NaN,0"),
            List.of("--offset", "1,"),
            List.of("--also", "definition.json"),
            List.of("--title"),
            List.of("--user-password"),
            List.of("--fonts"));
    for (List<String> options : wrong) {
      List<String> arguments = new ArrayList<>(List.of("definition.json", "data.json", "out.pdf", "--fonts", "fonts"));
      arguments.addAll(options);
      Result result = run(arguments.toArray(String[]::new));
      assertEquals(2, result.exitCode(), options + " " + result.err());
      assertTrue(result.err().contains(options.get(0)), options + " " + result.err());
      assertEquals(List.of(), pdfFiles(), options.toString());
    }
  }

  @Test
  void trace_は描画の記録を書き出し_値は_trace_values_のときだけ含める() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", LABEL);
    write("data.json", "[{\"values\":{\"name\":\"KOUSHI-7\"}}]");
    String[] base = {"definition.json", "data.json", "out.pdf", "--fonts", fonts.toString(), "--trace", "trace.json"};
    assertEquals(0, run(base).exitCode());
    String trace = Files.readString(directory.resolve("trace.json"));
    assertTrue(trace.startsWith("{\"traceVersion\":1,\"renderer\":\"java\""), trace);
    assertFalse(trace.contains("KOUSHI-7"), trace);
    assertEquals(0, run(with(base, "--trace-values")).exitCode());
    assertTrue(Files.readString(directory.resolve("trace.json")).contains("\"displayText\":\"KOUSHI-7\""));
  }

  @Test
  void trace_は複数のPDFや帳票を作る指定とは一緒に使えない() throws IOException {
    String[] base = {"definition.json", "data.json", "out.pdf", "--fonts", "fonts"};
    assertEquals(2, run(with(base, "--trace", "t.json", "--split", "2")).exitCode());
    assertEquals(2, run(with(base, "--trace", "t.json", "--also", "definition.json", "data.json")).exitCode());
    assertEquals(2, run(with(base, "--trace-values")).exitCode());
  }

  @Test
  void strictで描けないときは_trace_のファイルを作らない() throws IOException {
    Path fonts = fontsOrSkip();
    write("definition.json", RenderDiagnosticsTest.QR_LABEL);
    write("data.json", "[{\"values\":{\"lot\":\"LOT-123\"}}]");
    Result result =
        run("definition.json", "data.json", "out.pdf", "--fonts", fonts.toString(), "--strict", "--trace", "trace.json");
    assertEquals(1, result.exitCode(), result.err());
    assertFalse(Files.exists(directory.resolve("trace.json")));
  }

  private static String[] with(String[] base, String... more) {
    return Stream.concat(Stream.of(base), Stream.of(more)).toArray(String[]::new);
  }

  /** 終了コードと、標準エラーに出した文。 */
  record Result(int exitCode, String err) {}

  /** 引数のうちファイルの名前（.json・.pdf・.zpl・.sbpl で終わるもの）は、テストのフォルダの中の場所にして動かす。 */
  Result run(String... arguments) throws IOException {
    List<String> resolved = new ArrayList<>();
    for (String argument : arguments) {
      boolean isFile =
          argument.endsWith(".json")
              || argument.endsWith(".pdf")
              || argument.endsWith(".zpl")
              || argument.endsWith(".sbpl");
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

  void writeUnrelatedFiles() throws IOException {
    for (String name : UNRELATED_FILES) {
      write(name, "別のファイル");
    }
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
