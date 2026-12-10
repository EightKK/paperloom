package dev.paperloom.print;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** LPR（lpd://）の送信。RFC 1179 に従う偽のサーバ（127.0.0.1）で、送った命令とファイルを確かめる。 */
class LprPrinterTest {

  /**
   * 成功や「断られた」を確かめるテストの設定。遅い CI でも時間切れにならないよう長く待つ（Windows ではループバックの
   * 接続を断られるまでに 1〜2 秒かかる）。
   */
  private static final PrintSettings FAST =
      PrintSettings.builder().connectTimeout(Duration.ofSeconds(10)).responseTimeout(Duration.ofSeconds(5)).build();

  /** 時間切れになることを確かめるテストの設定。テストを長く止めないよう、応答は短く待つ。 */
  private static final PrintSettings SHORT_RESPONSE =
      PrintSettings.builder().connectTimeout(Duration.ofSeconds(10)).responseTimeout(Duration.ofMillis(300)).build();

  private static final byte[] DATA = "%PDF-1.7 データ".getBytes(java.nio.charset.StandardCharsets.UTF_8);

  /** 送り元のホスト名。プロセスごとに乱数の6文字を付ける（ほかのプロセスとファイル名が重ならないように）。 */
  private static final String HOST = "paperloom-[0-9a-z]{6}";

  private static final Pattern DATA_HEADER = Pattern.compile("\u0003([0-9]+) (dfA([0-9]{3})(" + HOST + "))");
  private static final Pattern CONTROL_HEADER = Pattern.compile("\u0002([0-9]+) (cfA([0-9]{3})(" + HOST + "))");

  private FakeLpdServer server;

  @AfterEach
  void 偽のサーバを閉じる() throws IOException {
    if (server != null) {
      server.close();
    }
  }

  private NetworkPrinter printerOf(FakeLpdServer fake) {
    server = fake;
    return NetworkPrinter.of(fake.uri("queue1"), FAST);
  }

  private PrintException failure(NetworkPrinter printer) {
    return assertThrows(PrintException.class, () -> printer.print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW)));
  }

  @Test
  void 受け取りの手順どおりに命令と制御ファイルとデータを送る() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer());
    PrintOptions options = PrintOptions.builder().jobName("納品書 D-1").userName("tanaka").build();

    PrintReceipt receipt = printer.print(PrintDocument.of(DATA, PrintDocument.FORMAT_PDF), options);
    server.awaitFinished();

    assertEquals(printer.address(), receipt.printer());
    assertTrue(receipt.job().isEmpty());
    assertEquals("\u0002queue1", server.queueLine());
    Matcher control = CONTROL_HEADER.matcher(server.controlHeader());
    assertTrue(control.matches(), server.controlHeader());
    Matcher data = DATA_HEADER.matcher(server.dataHeader());
    assertTrue(data.matches(), server.dataHeader());
    String number = control.group(3);
    String host = control.group(4);
    String dataName = data.group(2);
    assertEquals("dfA" + number + host, dataName);
    assertEquals(Integer.parseInt(control.group(1)), server.controlFile().length());
    assertEquals(DATA.length, Integer.parseInt(data.group(1)));
    assertEquals(
        "H" + host + "\nPtanaka\nJ??? D-1\nl" + dataName + "\nU" + dataName + "\nN??? D-1\n", server.controlFile());
    assertArrayEquals(DATA, server.data());
  }

  @Test
  void ファイル名のホストは_H_の行と同じで_プロセスごとの乱数を含む() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer());

    printer.print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW));
    server.awaitFinished();

    Matcher control = CONTROL_HEADER.matcher(server.controlHeader());
    Matcher data = DATA_HEADER.matcher(server.dataHeader());
    assertTrue(control.matches(), server.controlHeader());
    assertTrue(data.matches(), server.dataHeader());
    String host = control.group(4);
    assertEquals(host, data.group(4));
    assertTrue(server.controlFile().startsWith("H" + host + "\n"), server.controlFile());
    // RFC 1179 の H の行のホスト名は 31 文字まで。
    assertTrue(host.length() <= 31, host);
  }

  @ParameterizedTest
  @ValueSource(strings = {"ar-SA-u-nu-arab", "hi-IN-u-nu-deva", "th-TH-u-nu-thai", "fa-IR"})
  void 既定のロケールによらず_番号と長さはASCIIの数字で送る(String languageTag) throws Exception {
    Locale original = Locale.getDefault();
    Locale.setDefault(Locale.forLanguageTag(languageTag));
    try {
      NetworkPrinter printer = printerOf(new FakeLpdServer());
      printer.print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW), PrintOptions.builder().copies(2).build());
    } finally {
      Locale.setDefault(original);
    }
    server.awaitFinished();

    assertTrue(CONTROL_HEADER.matcher(server.controlHeader()).matches(), server.controlHeader());
    assertTrue(DATA_HEADER.matcher(server.dataHeader()).matches(), server.dataHeader());
    assertTrue(server.controlFile().chars().allMatch(c -> c < 0x80), server.controlFile());
  }

  @Test
  void 部数の分だけ_l_の行を繰り返す() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer());

    printer.print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW), PrintOptions.builder().copies(3).build());
    server.awaitFinished();

    List<String> lines = Arrays.asList(server.controlFile().split("\n"));
    String dataName = DATA_HEADER.matcher(server.dataHeader()).results().findFirst().orElseThrow().group(2);
    assertEquals(3, lines.stream().filter(("l" + dataName)::equals).count());
    assertEquals(1, lines.stream().filter(("U" + dataName)::equals).count());
  }

  @Test
  void 名前は印字できるASCIIだけにして切り_行を足せない() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer());
    String hostile = "a\nUdfAevil\n" + "x".repeat(300);
    PrintOptions options = PrintOptions.builder().jobName(hostile).userName("田中 太郎\r\nPevil").build();

    printer.print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW), options);
    server.awaitFinished();

    String[] lines = server.controlFile().split("\n", -1);
    // H・P・J・l・U・N と、末尾の改行の後ろの空の要素だけ。名前で行が増えていない。
    assertEquals(7, lines.length, server.controlFile());
    assertEquals("", lines[6]);
    assertEquals('H', lines[0].charAt(0));
    assertEquals('P', lines[1].charAt(0));
    assertTrue(lines[1].substring(1).matches("[\\x21-\\x7e]{1,31}"), lines[1]);
    assertEquals("P??_??__Pevil", lines[1]);
    assertEquals('J', lines[2].charAt(0));
    assertEquals(1 + 99, lines[2].length());
    assertEquals('l', lines[3].charAt(0));
    assertEquals('U', lines[4].charAt(0));
    assertEquals('N', lines[5].charAt(0));
    assertEquals(1 + 131, lines[5].length());
  }

  @Test
  void 日本語の名前は疑問符になる() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer());

    printer.print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW), PrintOptions.builder().jobName("請求書A").build());
    server.awaitFinished();

    assertTrue(server.controlFile().contains("\nJ???A\n"), server.controlFile());
    assertTrue(server.controlFile().contains("\nN???A\n"), server.controlFile());
  }

  @Test
  void 部数以外の指定は接続せずに断る() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer());
    PrintOptions options =
        PrintOptions.builder().copies(2).scaling(PrintOptions.Scaling.ACTUAL_SIZE).mediaSource("tray-1").build();

    PrintException error = failure(printer, options);

    assertEquals(PrintException.Reason.UNSUPPORTED_OPTION, error.reason());
    assertFalse(error.documentSent());
    assertTrue(error.getMessage().contains("scaling"), error.getMessage());
    assertTrue(error.getMessage().contains("mediaSource"), error.getMessage());
    assertFalse(error.getMessage().contains("copies"), error.getMessage());
    assertEquals(0, server.connections());
  }

  private PrintException failure(NetworkPrinter printer, PrintOptions options) {
    return assertThrows(
        PrintException.class, () -> printer.print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW), options));
  }

  @Test
  void キューを断られたら_キュー名を確かめるよう伝え_文書は送っていない() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer(FakeLpdServer.Fault.NAK, FakeLpdServer.STEP_QUEUE));

    PrintException error = failure(printer);
    server.awaitFinished();

    assertEquals(PrintException.Reason.REJECTED, error.reason());
    assertFalse(error.documentSent());
    assertTrue(error.getMessage().contains("キュー"), error.getMessage());
    assertNull(server.controlHeader());
  }

  @Test
  void 制御ファイルの予告を断られたら_拒否で文書は送っていない() throws Exception {
    NetworkPrinter printer =
        printerOf(new FakeLpdServer(FakeLpdServer.Fault.NAK, FakeLpdServer.STEP_CONTROL_HEADER));

    PrintException error = failure(printer);

    assertEquals(PrintException.Reason.REJECTED, error.reason());
    assertFalse(error.documentSent());
  }

  @Test
  void 制御ファイルを断られたら_拒否で文書は送っていない() throws Exception {
    NetworkPrinter printer =
        printerOf(new FakeLpdServer(FakeLpdServer.Fault.NAK, FakeLpdServer.STEP_CONTROL_FILE));

    PrintException error = failure(printer);
    server.awaitFinished();

    assertEquals(PrintException.Reason.REJECTED, error.reason());
    assertFalse(error.documentSent());
    assertNull(server.dataHeader());
  }

  @Test
  void データの予告を断られたら_拒否で文書は送っていない() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer(FakeLpdServer.Fault.NAK, FakeLpdServer.STEP_DATA_HEADER));

    PrintException error = failure(printer);
    server.awaitFinished();

    assertEquals(PrintException.Reason.REJECTED, error.reason());
    assertFalse(error.documentSent());
    assertNull(server.data());
  }

  @Test
  void データを最後に断られたら_拒否で文書は送り終えている() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer(FakeLpdServer.Fault.NAK, FakeLpdServer.STEP_DATA_FILE));

    PrintException error = failure(printer);
    server.awaitFinished();

    assertEquals(PrintException.Reason.REJECTED, error.reason());
    assertTrue(error.documentSent());
    assertArrayEquals(DATA, server.data());
  }

  @Test
  void 確認が来なければ時間切れ() throws Exception {
    server = new FakeLpdServer(FakeLpdServer.Fault.SILENT, FakeLpdServer.STEP_CONTROL_FILE);
    NetworkPrinter printer = NetworkPrinter.of(server.uri("queue1"), SHORT_RESPONSE);

    long start = System.nanoTime();
    PrintException error = failure(printer);
    Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

    assertEquals(PrintException.Reason.TIMEOUT, error.reason());
    assertFalse(error.documentSent());
    // 渡した応答の待ち時間（300 ミリ秒）で諦める。既定の設定で待てば、この上限を超える。
    assertTrue(elapsed.compareTo(Duration.ofSeconds(10)) < 0, "応答を " + elapsed + " 待った");
  }

  @ParameterizedTest
  @CsvSource({
    "1, false", "2, false", "3, false", "4, false", "5, true",
  })
  void 確認が1以外の0でない値でも_どの段階でも拒否(int step, boolean documentSent) throws Exception {
    // RFC 1179 は 0 以外の確認をすべて拒否とする。1 だけを拒否と読み違えないよう、2 を返す。
    NetworkPrinter printer = printerOf(new FakeLpdServer(FakeLpdServer.Fault.NAK, step, 2));

    PrintException error = failure(printer);
    server.awaitFinished();

    assertEquals(PrintException.Reason.REJECTED, error.reason());
    assertEquals(documentSent, error.documentSent());
  }

  @Test
  void ジョブの番号は3桁に収まるよう_999の次は0に戻る() {
    assertEquals(1, LprPrinter.nextJobNumber(0));
    assertEquals(999, LprPrinter.nextJobNumber(998));
    assertEquals(0, LprPrinter.nextJobNumber(999));
  }

  @Test
  void 利用者の名前は31文字で切り_DELは印字できない文字として疑問符にする() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer());
    PrintOptions options = PrintOptions.builder().userName("u".repeat(40)).build();

    printer.print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW), options);
    server.awaitFinished();

    String[] lines = server.controlFile().split("\n");
    assertEquals("P" + "u".repeat(31), lines[1]);
    // PrintOptions が制御文字を空白にするので、印刷の経路では DEL は届かない。制御ファイルの組み立てを直接確かめる。
    assertEquals("a?b~", LprControlFile.ascii("a\u007fb~", 99, false));
  }

  @Test
  void データの確認が来なければ時間切れで文書は送り始めている() throws Exception {
    server = new FakeLpdServer(FakeLpdServer.Fault.SILENT, FakeLpdServer.STEP_DATA_FILE);
    NetworkPrinter printer = NetworkPrinter.of(server.uri("queue1"), SHORT_RESPONSE);

    PrintException error = failure(printer);

    assertEquals(PrintException.Reason.TIMEOUT, error.reason());
    assertTrue(error.documentSent());
  }

  @Test
  void 確認の代わりに接続が閉じたら_接続が切れた扱い() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer(FakeLpdServer.Fault.EOF, FakeLpdServer.STEP_QUEUE));

    PrintException error = failure(printer);

    assertEquals(PrintException.Reason.CONNECTION_LOST, error.reason());
    assertFalse(error.documentSent());
  }

  @Test
  void データの確認の代わりに接続が閉じたら_文書は送り始めている() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer(FakeLpdServer.Fault.EOF, FakeLpdServer.STEP_DATA_FILE));

    PrintException error = failure(printer);

    assertEquals(PrintException.Reason.CONNECTION_LOST, error.reason());
    assertTrue(error.documentSent());
  }

  @Test
  void データの確認の後に切られても_受け付けられたジョブは成功のまま() throws Exception {
    NetworkPrinter printer =
        printerOf(new FakeLpdServer(FakeLpdServer.Fault.ACK_THEN_RESET, FakeLpdServer.STEP_DATA_FILE));

    PrintReceipt receipt = printer.print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW));
    server.awaitFinished();

    assertEquals(printer.address(), receipt.printer());
    assertArrayEquals(DATA, server.data());
  }

  @ParameterizedTest
  @ValueSource(strings = {"connectTimeout", "responseTimeout", "closeWait"})
  void とても長い待ち時間でも送れる(String setting) throws Exception {
    server = new FakeLpdServer();
    NetworkPrinter printer = NetworkPrinter.of(server.uri("queue1"), RawPrinterTest.foreverSettings(setting));

    printer.print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW));
    server.awaitFinished();

    assertArrayEquals(DATA, server.data());
  }

  @Test
  void キューの名前に命令を混ぜた送り先は作れず_プリンタへ何も届かない() throws Exception {
    server = new FakeLpdServer();

    assertThrows(IllegalArgumentException.class, () -> {
      PrinterAddress hostile = new PrinterAddress(PrintProtocol.LPR, "127.0.0.1", server.port(), "q\n\u0001evilqueue", false);
      new LprPrinter(hostile, FAST).print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW));
    });

    assertEquals(0, server.connections());
    assertNull(server.queueLine());
  }

  @Test
  void 閉じているポートは到達できない() throws Exception {
    try (ClosedPort closed = new ClosedPort()) {
      int port = closed.port();
      NetworkPrinter printer = NetworkPrinter.of("lpd://127.0.0.1:" + port + "/q", FAST);

      PrintException error = failure(printer);

      assertEquals(PrintException.Reason.UNREACHABLE, error.reason());
      assertFalse(error.documentSent());
    }
  }

  @Test
  void ジョブの番号は3桁で_続けて送ると変わる() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer());
    printer.print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW));
    String first = server.awaitFinished().dataHeader();
    server.close();
    NetworkPrinter second = printerOf(new FakeLpdServer());
    second.print(PrintDocument.of(DATA, PrintDocument.FORMAT_RAW));

    String next = server.awaitFinished().dataHeader();

    assertTrue(DATA_HEADER.matcher(first).matches(), first);
    assertTrue(DATA_HEADER.matcher(next).matches(), next);
    assertFalse(first.equals(next), "番号が同じ：" + first);
  }

  @Test
  void 状態は接続できることだけを確かめる() throws Exception {
    NetworkPrinter printer = printerOf(new FakeLpdServer());

    PrinterStatus status = printer.status();

    assertEquals(PrinterState.UNKNOWN, status.state());
    assertTrue(status.acceptingJobs());
  }
}
