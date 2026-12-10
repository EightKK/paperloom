package dev.paperloom.print;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Raw（socket://）の送信。偽のプリンタ（127.0.0.1）で確かめる。 */
class RawPrinterTest {

  /**
   * 遅い CI でも、成功や「断られた」が時間切れにならない設定（Windows ではループバックの接続を断られるまでに
   * 1〜2 秒かかる）。閉じるのを待つ時間は、閉じないプリンタのテストを長く止めないよう短くする（待ち時間が
   * 過ぎても成功なので、結果は変わらない）。
   */
  private static final PrintSettings FAST =
      PrintSettings.builder()
          .connectTimeout(Duration.ofSeconds(10))
          .responseTimeout(Duration.ofSeconds(5))
          .closeWait(Duration.ofMillis(200))
          .build();

  /** 受け取らないプリンタで時間切れになることを確かめる設定。 */
  private static final PrintSettings SHORT_RESPONSE =
      PrintSettings.builder()
          .connectTimeout(Duration.ofSeconds(10))
          .responseTimeout(Duration.ofMillis(500))
          .closeWait(Duration.ofMillis(200))
          .build();

  private FakeRawPrinter fake;

  @AfterEach
  void 偽のプリンタを閉じる() throws IOException {
    if (fake != null) {
      fake.close();
    }
  }

  private NetworkPrinter printerOf(FakeRawPrinter server) {
    fake = server;
    return NetworkPrinter.of(server.uri(), FAST);
  }

  private static byte[] randomBytes(int length) {
    byte[] bytes = new byte[length];
    new Random(42).nextBytes(bytes);
    return bytes;
  }

  @Test
  void 文書のバイト列がそのまま届き_サーバは送信の終わりを見る() throws Exception {
    NetworkPrinter printer = printerOf(new FakeRawPrinter(FakeRawPrinter.Behavior.RECEIVE_AND_CLOSE));
    byte[] data = randomBytes(100_000);

    PrintReceipt receipt = printer.print(PrintDocument.of(data, PrintDocument.FORMAT_RAW));

    assertArrayEquals(data, fake.awaitReceived());
    assertTrue(fake.endedWithHalfClose(), "送り終えたことを、接続を閉じずに半閉じで伝える");
    assertEquals(printer.address(), receipt.printer());
    assertTrue(receipt.job().isEmpty());
    assertTrue(receipt.ignoredAttributes().isEmpty());
  }

  @Test
  void ジョブの名前と利用者の名前は送らない() throws Exception {
    NetworkPrinter printer = printerOf(new FakeRawPrinter(FakeRawPrinter.Behavior.RECEIVE_AND_CLOSE));
    byte[] data = "^XA^XZ".getBytes();
    PrintOptions options = PrintOptions.builder().jobName("納品書").userName("tanaka").build();

    printer.print(PrintDocument.of(data, PrintDocument.FORMAT_RAW), options);

    assertArrayEquals(data, fake.awaitReceived());
  }

  @Test
  void 指定を伝えられないので接続せずに断る() throws Exception {
    NetworkPrinter printer = printerOf(new FakeRawPrinter(FakeRawPrinter.Behavior.RECEIVE_AND_CLOSE));
    PrintOptions options =
        PrintOptions.builder().copies(2).sides(PrintOptions.Sides.TWO_SIDED_LONG_EDGE).build();

    PrintException error =
        assertThrows(PrintException.class, () -> printer.print(PrintDocument.pdf(randomBytes(10)), options));

    assertEquals(PrintException.Reason.UNSUPPORTED_OPTION, error.reason());
    assertFalse(error.documentSent());
    assertTrue(error.getMessage().contains("copies"), error.getMessage());
    assertTrue(error.getMessage().contains("sides"), error.getMessage());
    assertTrue(error.getMessage().contains("IPP"), error.getMessage());
    assertEquals(0, fake.connections());
  }

  @Test
  void 閉じているポートは到達できないとして文書を送っていない() throws Exception {
    try (ClosedPort closed = new ClosedPort()) {
      int port = closed.port();
      NetworkPrinter printer = NetworkPrinter.of("socket://127.0.0.1:" + port, FAST);

      PrintException error =
          assertThrows(PrintException.class, () -> printer.print(PrintDocument.pdf(randomBytes(10))));

      assertEquals(PrintException.Reason.UNREACHABLE, error.reason());
      assertFalse(error.documentSent());
      assertTrue(error.getMessage().contains("127.0.0.1:" + port), error.getMessage());
    }
  }

  @Test
  void 名前を引けないホストは到達できない() {
    NetworkPrinter printer = NetworkPrinter.of("socket://printer.invalid", FAST);

    PrintException error =
        assertThrows(PrintException.class, () -> printer.print(PrintDocument.pdf(randomBytes(10))));

    assertEquals(PrintException.Reason.UNREACHABLE, error.reason());
    assertFalse(error.documentSent());
  }

  @Test
  void 閉じないサーバでも_待ち時間の後に成功とする() throws Exception {
    fake = new FakeRawPrinter(FakeRawPrinter.Behavior.RECEIVE_AND_HOLD);
    // 閉じるのを待つ時間だけを短くする。ほかの待ち時間（応答 30 秒）で待っていないことを、上限で確かめる。
    NetworkPrinter printer = NetworkPrinter.of(fake.uri(), PrintSettings.builder()
        .connectTimeout(Duration.ofSeconds(10))
        .responseTimeout(Duration.ofSeconds(30))
        .closeWait(Duration.ofMillis(200))
        .build());
    byte[] data = randomBytes(1000);

    long start = System.nanoTime();
    PrintReceipt receipt = printer.print(PrintDocument.of(data, PrintDocument.FORMAT_RAW));
    Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

    assertArrayEquals(data, fake.awaitReceived());
    assertEquals(printer.address(), receipt.printer());
    assertTrue(elapsed.compareTo(Duration.ofMillis(150)) >= 0, "closeWait を待つはず：" + elapsed);
    assertTrue(elapsed.compareTo(Duration.ofSeconds(15)) < 0, "closeWait でなく応答の待ち時間で待った：" + elapsed);
  }

  @Test
  void 受け取らないサーバへの書き込みは_時間内に諦めて文書を送り始めたことを伝える() throws Exception {
    // 受信バッファを小さくして、16 MiB が収まらないようにする。接続の待ち時間（10 秒）ではなく、応答の待ち時間
    // （500 ミリ秒）で諦めることを確かめる（NetworkPrinter.of に渡した設定を使うことも、ここで確かめる）。
    fake = new FakeRawPrinter(FakeRawPrinter.Behavior.IGNORE, 4096, 0);
    NetworkPrinter printer = NetworkPrinter.of(fake.uri(), SHORT_RESPONSE);
    byte[] data = new byte[16 * 1024 * 1024];

    long start = System.nanoTime();
    PrintException error =
        assertThrows(PrintException.class, () -> printer.print(PrintDocument.of(data, PrintDocument.FORMAT_RAW)));
    Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

    assertEquals(PrintException.Reason.TIMEOUT, error.reason());
    assertTrue(error.documentSent());
    assertTrue(elapsed.compareTo(Duration.ofSeconds(5)) < 0, "応答の待ち時間で諦めるはず：" + elapsed);
  }

  @Test
  void 途中で切られたら接続が切れた扱いで文書を送り始めたことを伝える() throws Exception {
    // 書き込みの途中で切られても、書き終えた後の確認で切られたと分かっても、同じ結果になる（ソケットのバッファの
    // 大きさによらない）。
    NetworkPrinter printer =
        printerOf(new FakeRawPrinter(FakeRawPrinter.Behavior.RESET_AFTER_BYTES, 0, 1000));
    byte[] data = new byte[16 * 1024 * 1024];

    PrintException error =
        assertThrows(PrintException.class, () -> printer.print(PrintDocument.of(data, PrintDocument.FORMAT_RAW)));

    assertEquals(PrintException.Reason.CONNECTION_LOST, error.reason());
    assertTrue(error.documentSent());
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 1000})
  void 送り終えた後に切られたら_成功とせず接続が切れた扱いで文書を送ったことを伝える(int resetAfterBytes)
      throws Exception {
    // 1 KiB はソケットのバッファに必ず収まるので、書き込みは成功し、切られたことは送り終えた後にしか分からない。
    NetworkPrinter printer =
        printerOf(new FakeRawPrinter(FakeRawPrinter.Behavior.RESET_AFTER_BYTES, 0, resetAfterBytes));
    byte[] data = randomBytes(1024);

    PrintException error =
        assertThrows(PrintException.class, () -> printer.print(PrintDocument.of(data, PrintDocument.FORMAT_RAW)));

    assertEquals(PrintException.Reason.CONNECTION_LOST, error.reason());
    assertTrue(error.documentSent());
  }

  @Test
  void 接続は接続の待ち時間で待ち_応答の待ち時間では待たない() throws Exception {
    // 応答の待ち時間を 1 ナノ秒にする。接続をこの時間で待てば、ループバックでも間に合わずに失敗する。
    fake = new FakeRawPrinter(FakeRawPrinter.Behavior.RECEIVE_AND_CLOSE);
    NetworkPrinter printer = NetworkPrinter.of(fake.uri(), PrintSettings.builder()
        .connectTimeout(Duration.ofSeconds(10))
        .responseTimeout(Duration.ofNanos(1))
        .closeWait(Duration.ofSeconds(5))
        .build());
    byte[] data = randomBytes(100);

    printer.print(PrintDocument.of(data, PrintDocument.FORMAT_RAW));

    assertArrayEquals(data, fake.awaitReceived());
  }

  @ParameterizedTest
  @ValueSource(strings = {"connectTimeout", "responseTimeout", "closeWait"})
  // 送信の終わりを伝えそこなうと、閉じるのを無期限に待ち続ける。テスト全体を止めないよう上限を置く。
  @Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
  void とても長い待ち時間でも送れる(String setting) throws Exception {
    NetworkPrinter printer = printerOf(new FakeRawPrinter(FakeRawPrinter.Behavior.RECEIVE_AND_CLOSE));
    PrintSettings forever = foreverSettings(setting);
    byte[] data = randomBytes(1000);

    NetworkPrinter.of(printer.address().uri(), forever).print(PrintDocument.of(data, PrintDocument.FORMAT_RAW));

    assertArrayEquals(data, fake.awaitReceived());
  }

  @ParameterizedTest
  @ValueSource(strings = {"connectTimeout", "responseTimeout", "closeWait"})
  void とても長い待ち時間でも_接続できなければ到達できない(String setting) throws Exception {
    try (ClosedPort closed = new ClosedPort()) {
      NetworkPrinter printer = NetworkPrinter.of("socket://127.0.0.1:" + closed.port(), foreverSettings(setting));

      PrintException error = assertThrows(PrintException.class, printer::status);

      assertEquals(PrintException.Reason.UNREACHABLE, error.reason());
      assertFalse(error.getCause() instanceof ArithmeticException, String.valueOf(error.getCause()));
    }
  }

  /** 1つの待ち時間だけを、Duration で表せる最も長い時間にした設定。 */
  static PrintSettings foreverSettings(String setting) {
    Duration forever = ChronoUnit.FOREVER.getDuration();
    PrintSettings.Builder builder = PrintSettings.builder()
        .connectTimeout(Duration.ofSeconds(10))
        .responseTimeout(Duration.ofSeconds(5))
        .closeWait(Duration.ofSeconds(5));
    return switch (setting) {
      case "connectTimeout" -> builder.connectTimeout(forever).build();
      case "responseTimeout" -> builder.responseTimeout(forever).build();
      case "closeWait" -> builder.closeWait(forever).build();
      default -> throw new IllegalArgumentException(setting);
    };
  }

  @Test
  void 状態は接続できることだけを確かめる() throws Exception {
    NetworkPrinter printer = printerOf(new FakeRawPrinter(FakeRawPrinter.Behavior.RECEIVE_AND_CLOSE));

    PrinterStatus status = printer.status();

    assertEquals(PrinterState.UNKNOWN, status.state());
    assertTrue(status.acceptingJobs());
    assertEquals(0, fake.awaitReceived().length, "何も送らない");
  }

  @Test
  void 接続できなければ状態の問い合わせは到達できない() throws Exception {
    try (ClosedPort closed = new ClosedPort()) {
      int port = closed.port();
      NetworkPrinter printer = NetworkPrinter.of("socket://127.0.0.1:" + port, FAST);

      PrintException error = assertThrows(PrintException.class, printer::status);

      assertEquals(PrintException.Reason.UNREACHABLE, error.reason());
      assertFalse(error.documentSent());
    }
  }
}
