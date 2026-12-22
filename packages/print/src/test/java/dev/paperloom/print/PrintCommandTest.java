package dev.paperloom.print;

import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import java.util.Optional;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** コマンドライン（PrintCommand）の終了コードと出力。送り先は偽のプリンタ（127.0.0.1）。 */
class PrintCommandTest {

  private static final byte[] CONTENT = "%PDF-1.7 テスト".getBytes(StandardCharsets.UTF_8);

  @TempDir Path directory;

  private FakeRawPrinter raw;
  private FakeLpdServer lpd;

  @AfterEach
  void 偽のサーバを閉じる() throws IOException {
    if (raw != null) {
      raw.close();
    }
    if (lpd != null) {
      lpd.close();
    }
  }

  private record Result(int exitCode, String out, String err) {}

  private Result run(String... arguments) {
    return runWithLimit(PrintCommand.MAX_FILE_BYTES, arguments);
  }

  /** 読めるファイルの大きさの上限を変えて実行する（上限を超える大きなファイルを作らずに確かめるため）。 */
  private Result runWithLimit(long maxFileBytes, String... arguments) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();
    int exitCode =
        PrintCommand.run(
            arguments, new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8),
            maxFileBytes);
    return new Result(exitCode, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
  }

  private Path file(String name) throws IOException {
    Path path = directory.resolve(name);
    Files.write(path, CONTENT);
    return path;
  }

  private void assertUsageError(Result result, String expectedMessage) {
    assertEquals(2, result.exitCode(), result.err());
    assertTrue(result.err().contains(expectedMessage), result.err());
    assertTrue(result.err().contains("使い方"), result.err());
  }

  @Test
  void 引数がなければ使い方を出して終了コード_2() {
    assertUsageError(run(), "プリンタのURI");
  }

  @Test
  void ファイルがなければ使い方を出して終了コード_2() {
    assertUsageError(run("socket://127.0.0.1:9", "missing.pdf"), "ファイルを読めません");
  }

  @Test
  void 通常のファイルでなければ読まずに終了コード_2() {
    // /dev/zero は終わりなく読めるので、読むとメモリーを使い切る。ない環境（Windows）では、ディレクトリで確かめる。
    Path special = Files.exists(Path.of("/dev/zero")) ? Path.of("/dev/zero") : directory;

    assertUsageError(run("socket://127.0.0.1:9", special.toString()), "通常のファイルではありません");
  }

  @Test
  void ファイル名のないパスでも終了コード_2() {
    assertUsageError(run("socket://127.0.0.1:9", directory.getRoot().toString()), "通常のファイルではありません");
  }

  @Test
  void 上限より大きなファイルは読まずに終了コード_2() throws Exception {
    String pdf = file("a.pdf").toString();

    assertUsageError(runWithLimit(CONTENT.length - 1, "socket://127.0.0.1:9", pdf), "大きすぎます");
    raw = new FakeRawPrinter(FakeRawPrinter.Behavior.RECEIVE_AND_CLOSE);
    Result exact = runWithLimit(CONTENT.length, raw.uri(), pdf);
    assertEquals(0, exact.exitCode(), exact.err());
    assertArrayEquals(CONTENT, raw.awaitReceived(), "上限ちょうどなら読んで送る");
  }

  @Test
  void 読める大きさの上限は配列に収まる大きさ() {
    assertEquals(Integer.MAX_VALUE - 8, PrintCommand.MAX_FILE_BYTES);
  }

  @Test
  void 知らない指定は終了コード_2() throws IOException {
    assertUsageError(run("socket://127.0.0.1:9", file("a.pdf").toString(), "--unknown", "1"), "--unknown");
  }

  @Test
  void 値の誤りは終了コード_2() throws IOException {
    String pdf = file("a.pdf").toString();
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--copies", "abc"), "--copies");
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--copies", "0"), "部数");
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--sides", "both"), "--sides");
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--media-size", "210"), "--media-size");
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--connect-timeout", "0"), "connectTimeout");
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--copies"), "値が要ります");
  }

  @Test
  void 最後に書いた知らない指定も_値が要るではなく知らない指定と伝える() throws IOException {
    Result result = run("socket://127.0.0.1:9", file("a.pdf").toString(), "--bogus");

    assertUsageError(result, "知らない指定です：--bogus");
    assertFalse(result.err().contains("値が要ります"), result.err());
  }

  @Test
  void 指定の値の代わりに次の指定を書いたら断る() throws IOException {
    String pdf = file("a.pdf").toString();
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--job-name", "--copies", "2"), "--job-name");
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--user-name", "--strict"), "--user-name");
  }

  @Test
  void 同じ指定を2度書いたら断る() throws IOException {
    String pdf = file("a.pdf").toString();
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--copies", "2", "--copies", "3"), "--copies");
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--strict", "--strict"), "--strict");
    assertUsageError(run("socket://127.0.0.1:9", "--status", "--status"), "--status");
  }

  @Test
  void 状態の確認に印刷の指定は書けない_待ち時間は書ける() throws Exception {
    for (String[] option : new String[][] {
      {"--copies", "2"}, {"--format", "application/pdf"}, {"--strict"}, {"--job-name", "a"}, {"--media", "iso_a4_210x297mm"}
    }) {
      String[] arguments = new String[option.length + 2];
      arguments[0] = "socket://127.0.0.1:9";
      arguments[1] = "--status";
      System.arraycopy(option, 0, arguments, 2, option.length);
      assertUsageError(run(arguments), option[0]);
    }
    raw = new FakeRawPrinter(FakeRawPrinter.Behavior.RECEIVE_AND_CLOSE);

    Result result = run(raw.uri(), "--status", "--connect-timeout", "10", "--response-timeout", "5");

    assertEquals(0, result.exitCode(), result.err());
  }

  @Test
  void 用紙の名前とジョブの名前と利用者の名前は_それぞれの項目になる() {
    PrintArguments parsed =
        PrintArguments.parse(
            new String[] {
              "ipp://h/ipp/print", "a.pdf", "--media", "iso_a4_210x297mm", "--job-name", "伝票",
              "--user-name", "tanaka", "--format", "image/pwg-raster"
            });

    PrintOptions options = parsed.options();
    assertEquals("iso_a4_210x297mm", options.mediaName().orElseThrow());
    assertTrue(options.mediaSource().isEmpty());
    assertTrue(options.mediaSize().isEmpty());
    assertEquals("伝票", options.jobName());
    assertEquals("tanaka", options.userName());
    assertEquals("image/pwg-raster", parsed.format());
  }

  @ParameterizedTest
  @ValueSource(strings = {"NaN", "Infinity", "-Infinity"})
  void 数でない待ち時間は使い方の誤り(String seconds) throws IOException {
    String pdf = file("a.pdf").toString();
    // 長さの上限や 0 以下の誤りではなく、秒数として読めないと伝える。
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--connect-timeout", seconds), "--connect-timeout は秒数で書いてください");
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--response-timeout", seconds), "--response-timeout は秒数で書いてください");
  }

  @Test
  void プリンタが守れなかった指定を警告として出す() {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    PrinterAddress address = PrinterAddress.parse("ipp://h/ipp/print");
    PrintReceipt receipt = new PrintReceipt(
        address, Optional.of(new JobStatus(7, JobState.PENDING, List.of())), List.of("sides", "print-scaling"));

    PrintCommand.showReceipt(new PrintStream(out, true, StandardCharsets.UTF_8), receipt);

    String shown = out.toString(StandardCharsets.UTF_8);
    assertTrue(shown.contains("ジョブ：7"), shown);
    assertTrue(shown.contains("警告：プリンタは指定「sides」を守れませんでした"), shown);
    assertTrue(shown.contains("警告：プリンタは指定「print-scaling」を守れませんでした"), shown);
  }

  @Test
  void ありえない長さの待ち時間は使い方の誤り() throws IOException {
    String pdf = file("a.pdf").toString();
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--response-timeout", "1e300"), "--response-timeout");
    assertUsageError(run("socket://127.0.0.1:9", pdf, "--connect-timeout", "1e12"), "--connect-timeout");
    assertUsageError(run("socket://127.0.0.1:9", "--status", "--response-timeout", "Infinity"), "--response-timeout");
  }

  @Test
  void URIの誤りは終了コード_2() throws IOException {
    assertUsageError(run("ftp://printer", file("a.pdf").toString()), "プリンタの URI が誤っています");
  }

  @Test
  void 状態の確認にファイルは書けない() throws IOException {
    assertUsageError(run("socket://127.0.0.1:9", file("a.pdf").toString(), "--status"), "--status");
  }

  @Test
  void Rawのプリンタへ送ると終了コード_0_でファイルの中身が届く() throws Exception {
    raw = new FakeRawPrinter(FakeRawPrinter.Behavior.RECEIVE_AND_CLOSE);

    Result result = run(raw.uri(), file("a.pdf").toString());

    assertEquals(0, result.exitCode(), result.err());
    assertTrue(result.out().contains("送りました：" + raw.uri()), result.out());
    assertArrayEquals(CONTENT, raw.awaitReceived());
  }

  @Test
  void 部数はLPRの制御ファイルへ伝わる() throws Exception {
    lpd = new FakeLpdServer();

    Result result = run(lpd.uri("q"), file("a.pdf").toString(), "--copies", "2", "--job-name", "伝票", "--user-name", "tanaka");
    lpd.awaitFinished();

    assertEquals(0, result.exitCode(), result.err());
    assertArrayEquals(CONTENT, lpd.data());
    String control = lpd.controlFile();
    assertEquals(2, control.lines().filter(line -> line.startsWith("l")).count(), control);
    assertTrue(control.contains("\nPtanaka\n"), control);
    assertTrue(control.contains("\nJ??\n"), control);
  }

  @Test
  void 伝えられない指定はプリンタへ送らず終了コード_1_で理由を出す() throws Exception {
    raw = new FakeRawPrinter(FakeRawPrinter.Behavior.RECEIVE_AND_CLOSE);

    Result result = run(raw.uri(), file("a.pdf").toString(), "--sides", "two-sided-long-edge");

    assertEquals(1, result.exitCode());
    assertTrue(result.err().contains("UNSUPPORTED_OPTION"), result.err());
    assertTrue(result.err().contains("sides"), result.err());
    assertFalse(result.err().contains("印刷されたかもしれません"), result.err());
    assertEquals(0, raw.connections());
  }

  @Test
  void 接続できなければ終了コード_1_で理由を出す() throws Exception {
    try (ClosedPort closed = new ClosedPort()) {
      int port = closed.port();

      Result result = run("socket://127.0.0.1:" + port, file("a.pdf").toString());

      assertEquals(1, result.exitCode());
      assertTrue(result.err().contains("UNREACHABLE"), result.err());
    }
  }

  @Test
  void 送り始めた後の失敗は印刷されたかもしれないと知らせる() throws Exception {
    lpd = new FakeLpdServer(FakeLpdServer.Fault.NAK, FakeLpdServer.STEP_DATA_FILE);

    Result result = run(lpd.uri("q"), file("a.pdf").toString());

    assertEquals(1, result.exitCode());
    assertTrue(result.err().contains("REJECTED"), result.err());
    assertTrue(result.err().contains("印刷されたかもしれません"), result.err());
  }

  @Test
  void 状態の確認は接続できれば終了コード_0() throws Exception {
    raw = new FakeRawPrinter(FakeRawPrinter.Behavior.RECEIVE_AND_CLOSE);

    Result result = run(raw.uri(), "--status");

    assertEquals(0, result.exitCode(), result.err());
    assertTrue(result.out().contains("状態：UNKNOWN"), result.out());
    assertTrue(result.out().contains("受け付け：はい"), result.out());
  }

  @Test
  void 形式は拡張子で決まり_formatで変えられる() throws Exception {
    assertEquals(PrintDocument.FORMAT_PDF, PrintArguments.parse(new String[] {"socket://h", "a.pdf"}).format());
    assertEquals(PrintDocument.FORMAT_PDF, PrintArguments.parse(new String[] {"socket://h", "A.PDF"}).format());
    assertEquals(PrintDocument.FORMAT_RAW, PrintArguments.parse(new String[] {"socket://h", "a.zpl"}).format());
    assertEquals(
        "image/pwg-raster",
        PrintArguments.parse(new String[] {"socket://h", "a.pdf", "--format", "image/pwg-raster"}).format());
  }

  @Test
  void 指定は印刷の指定と接続の設定になる() {
    PrintArguments parsed =
        PrintArguments.parse(
            new String[] {
              "ipp://h/ipp/print", "a.pdf", "--copies", "3", "--sides", "two-sided-short-edge", "--color", "monochrome",
              "--scaling", "none", "--media-size", "210x297", "--media-source", "tray-2", "--strict",
              "--connect-timeout", "1.5", "--response-timeout", "10"
            });

    PrintOptions options = parsed.options();
    assertEquals(3, options.copies().orElseThrow());
    assertEquals(PrintOptions.Sides.TWO_SIDED_SHORT_EDGE, options.sides().orElseThrow());
    assertEquals(PrintOptions.ColorMode.MONOCHROME, options.colorMode().orElseThrow());
    assertEquals(PrintOptions.Scaling.ACTUAL_SIZE, options.scaling().orElseThrow());
    assertEquals(new PrintOptions.MediaSize(210, 297), options.mediaSize().orElseThrow());
    assertEquals("tray-2", options.mediaSource().orElseThrow());
    assertTrue(options.mediaName().isEmpty());
    assertTrue(options.strict());
    assertEquals(1500, parsed.settings().connectTimeout().toMillis());
    assertEquals(10_000, parsed.settings().responseTimeout().toMillis());
  }
}
