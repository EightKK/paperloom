package dev.paperloom.print.ipp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.paperloom.print.ClosedPort;
import dev.paperloom.print.IppPrinter;
import dev.paperloom.print.NetworkPrinter;
import dev.paperloom.print.PrintDocument;
import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintException.Reason;
import dev.paperloom.print.PrintProtocol;
import dev.paperloom.print.PrintSettings;
import dev.paperloom.print.PrinterAddress;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** IppPrinter の失敗：IPP の状態・HTTP の状態・通信の失敗を、理由と「文書を送ったか」に分ける。 */
class IppPrinterFailureTest {

  /** 応答しないプリンタを待つ時間。テストを長く止めないよう短くする。 */
  static final Duration SHORT_RESPONSE_TIMEOUT = Duration.ofMillis(300);

  FakeIppPrinter fake;
  IppPrinter printer;

  @BeforeEach
  void start() throws IOException {
    fake = FakeIppPrinter.start();
    printer = new IppPrinter(fake.address(), IppPrinterPrintTest.SETTINGS);
  }

  @AfterEach
  void stop() {
    fake.close();
  }

  @ParameterizedTest
  @CsvSource({
    "0x040A, client-error-document-format-not-supported, UNSUPPORTED_FORMAT, false",
    "0x040B, client-error-attributes-or-values-not-supported, UNSUPPORTED_OPTION, false",
    "0x040E, client-error-conflicting-attributes, UNSUPPORTED_OPTION, false",
    "0x0502, server-error-service-unavailable, BUSY, false",
    "0x0504, server-error-device-error, BUSY, false",
    "0x0505, server-error-temporary-error, BUSY, false",
    "0x0506, server-error-not-accepting-jobs, BUSY, false",
    "0x0507, server-error-busy, BUSY, false",
    "0x050B, server-error-too-many-jobs, BUSY, false",
    "0x0400, client-error-bad-request, REJECTED, false",
    "0x0401, client-error-forbidden, REJECTED, false",
    "0x0402, client-error-not-authenticated, REJECTED, false",
    "0x0403, client-error-not-authorized, REJECTED, false",
    "0x0404, client-error-not-possible, REJECTED, false",
    "0x0406, client-error-not-found, REJECTED, false",
    "0x0407, client-error-gone, REJECTED, false",
    "0x0500, server-error-internal-error, REJECTED, false",
    "0x0501, server-error-operation-not-supported, REJECTED, false",
    "0x04FF, client-error, REJECTED, false",
    // 送っている途中で取り消された。ジョブはできていて、一部が印刷されたかもしれない。
    "0x0508, server-error-job-canceled, REJECTED, true",
  })
  void IPP_の失敗の状態を理由に分け_文書を送ったかを決める(
      String code, String keyword, Reason reason, boolean documentSent) {
    int status = Integer.decode(code);
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.response(request, status)));

    PrintException error = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));
    PrintException query = assertThrows(PrintException.class, printer::status);

    assertEquals(reason, error.reason());
    assertEquals(documentSent, error.documentSent());
    assertTrue(error.getMessage().contains(keyword), error.getMessage());
    assertTrue(error.getMessage().contains(String.format(Locale.ROOT, "0x%04X", status)), error.getMessage());
    assertEquals(reason, query.reason());
    assertFalse(query.documentSent(), "文書のない操作では、文書を送っていない");
  }

  @ParameterizedTest
  @CsvSource({"0x0400", "0x0504", "0x0507"})
  void 失敗の応答でもジョブができていれば_文書を送った扱いにする(String code) {
    int status = Integer.decode(code);
    fake.respond(request -> FakeIppPrinter.Reply.ipp(
        FakeIppPrinter.response(request, status, IppPrinterPrintTest.job(9, 7, "job-canceled-by-system"))));

    PrintException print = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));
    PrintException job = assertThrows(PrintException.class, () -> printer.job(9));
    PrintException cancel = assertThrows(PrintException.class, () -> printer.cancel(9));

    assertTrue(print.documentSent());
    assertFalse(job.documentSent());
    assertFalse(cancel.documentSent());
  }

  @Test
  void 失敗の応答のジョブの属性にジョブの番号がなければ_文書を送っていない扱いのまま() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.response(request, 0x0400,
        new IppGroup(IppTag.JOB_ATTRIBUTES, List.of(IppAttribute.of("job-state", IppValue.enumValue(7)))))));

    PrintException print = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));

    assertFalse(print.documentSent());
  }

  /** 端末やログを書き換える文字を混ぜ、長くした、プリンタからの文字列。 */
  static final String HOSTILE_TEXT = "evil\r\nFAKE LOG LINE \u001b[2J\u0007" + "x".repeat(60_000);

  @Test
  void プリンタの説明と対応していない指定の名前は_制御文字を除いて長さを切って書く() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(new IppMessage(request.version(),
        IppStatus.CLIENT_ERROR_ATTRIBUTES_OR_VALUES_NOT_SUPPORTED, request.requestId(), List.of(
            new IppGroup(IppTag.OPERATION_ATTRIBUTES, List.of(
                IppAttribute.of("attributes-charset", IppValue.charset("utf-8")),
                IppAttribute.of("attributes-natural-language", IppValue.naturalLanguage("en")),
                IppAttribute.of("status-message", new IppValue.Text(IppTag.TEXT_WITHOUT_LANGUAGE, HOSTILE_TEXT)))),
            new IppGroup(IppTag.UNSUPPORTED_ATTRIBUTES, List.of(
                IppAttribute.of(HOSTILE_TEXT, IppValue.keyword("x"))))))));

    PrintException error = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));

    assertNoControlCharacters(error.getMessage());
    assertTrue(error.getMessage().contains("evil  FAKE LOG LINE  [2J "), error.getMessage());
    // 説明と名前は 255 文字ずつまで。ほかはライブラリが書く、決まった長さの文。
    assertTrue(error.getMessage().length() < 255 * 2 + 300, String.valueOf(error.getMessage().length()));
  }

  static void assertNoControlCharacters(String text) {
    assertTrue(text.codePoints().noneMatch(Character::isISOControl), text);
  }

  @Test
  void 版_1_1_でも版に対応しなければ_REJECTED_で送り直しは1度だけ() {
    fake.respond(request ->
        FakeIppPrinter.Reply.ipp(FakeIppPrinter.response(request, IppStatus.SERVER_ERROR_VERSION_NOT_SUPPORTED)));

    PrintException error = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));

    assertEquals(Reason.REJECTED, error.reason());
    assertFalse(error.documentSent(), "版に対応しないと答えたプリンタは、要求を処理していない");
    assertEquals(List.of(IppMessage.VERSION_2_0, IppMessage.VERSION_1_1),
        fake.received().stream().map(received -> received.request().version()).toList());
  }

  @ParameterizedTest
  @CsvSource({"0", "-1", "-2147483648"})
  void 成功の応答のジョブの番号が_1_より小さければ_INVALID_RESPONSE_で文書は送った扱い(int jobId) {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(
        FakeIppPrinter.success(request, IppPrinterPrintTest.job(jobId, 3, "none"))));

    PrintException print = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));

    assertEquals(Reason.INVALID_RESPONSE, print.reason());
    assertTrue(print.documentSent());
    assertTrue(print.getMessage().contains("job-id"), print.getMessage());
  }

  @ParameterizedTest
  @CsvSource({"0x0000", "0x0001", "0x0002", "0x0003", "0x00FF"})
  void 成功の番号は_0x0000_から_0x00FF_まで(String code) {
    int status = Integer.decode(code);
    fake.respond(request -> FakeIppPrinter.Reply.ipp(
        FakeIppPrinter.response(request, status, IppPrinterPrintTest.job(5, 3, "none"))));

    assertEquals(5, printer.print(IppPrinterPrintTest.PDF).job().orElseThrow().id());
  }

  @Test
  void 番号_0x0100_は成功ではない() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.response(request, 0x0100)));

    PrintException error = assertThrows(PrintException.class, printer::status);

    assertTrue(error.getMessage().contains("0x0100"), error.getMessage());
  }

  @Test
  void 版_1_1_でも通らなかったら覚えず_次も_2_0_から2度だけ送る() {
    fake.respond(request ->
        FakeIppPrinter.Reply.ipp(FakeIppPrinter.response(request, IppStatus.SERVER_ERROR_VERSION_NOT_SUPPORTED)));

    assertThrows(PrintException.class, printer::status);
    assertThrows(PrintException.class, printer::status);

    assertEquals(
        List.of(IppMessage.VERSION_2_0, IppMessage.VERSION_1_1, IppMessage.VERSION_2_0, IppMessage.VERSION_1_1),
        fake.received().stream().map(received -> received.request().version()).toList());
  }

  @Test
  void 版_1_1_で送っているときに版に対応しないと答えられたら_送り直さない() {
    // 1度目は 2.0 を断り 1.1 を受け付けて、1.1 を覚えさせる。その後は 1.1 も断る。
    AtomicInteger calls = new AtomicInteger();
    fake.respond(request -> FakeIppPrinter.Reply.ipp(
        calls.incrementAndGet() == 2
            ? FakeIppPrinter.success(request)
            : FakeIppPrinter.response(request, IppStatus.SERVER_ERROR_VERSION_NOT_SUPPORTED)));
    printer.status();

    PrintException error = assertThrows(PrintException.class, printer::status);

    assertEquals(Reason.REJECTED, error.reason());
    assertEquals(List.of(IppMessage.VERSION_2_0, IppMessage.VERSION_1_1, IppMessage.VERSION_1_1),
        fake.received().stream().map(received -> received.request().version()).toList());
  }

  @Test
  void 成功の応答にジョブの番号がなければ_INVALID_RESPONSE_で文書は送った扱い() {
    PrintException error = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));

    assertEquals(Reason.INVALID_RESPONSE, error.reason());
    assertTrue(error.documentSent());
  }

  @Test
  void 認証を求める_HTTP_401_と_403_は_REJECTED() {
    for (int status : new int[] {401, 403}) {
      fake.respond(request -> FakeIppPrinter.Reply.http(status));

      PrintException error = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));

      assertEquals(Reason.REJECTED, error.reason());
      assertFalse(error.documentSent());
      assertTrue(error.getMessage().contains("認証"), error.getMessage());
    }
  }

  @Test
  void パスのない_HTTP_404_は_REJECTED_で_URI_を示す() {
    fake.respond(request -> FakeIppPrinter.Reply.http(404));

    PrintException error = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));

    assertEquals(Reason.REJECTED, error.reason());
    assertFalse(error.documentSent());
    assertTrue(error.getMessage().contains(fake.address().uri()), error.getMessage());
  }

  @Test
  void TLS_を求める_HTTP_426_は_REJECTED_で_ipps_を勧める() {
    fake.respond(request -> FakeIppPrinter.Reply.http(426));

    PrintException error = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));

    assertEquals(Reason.REJECTED, error.reason());
    assertTrue(error.getMessage().contains("ipps://"), error.getMessage());
  }

  @Test
  void HTTP_503_は_BUSY_で_ほかの状態は_INVALID_RESPONSE() {
    fake.respond(request -> FakeIppPrinter.Reply.http(503));
    PrintException busy = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));
    fake.respond(request -> FakeIppPrinter.Reply.http(500));
    PrintException other = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));

    assertEquals(Reason.BUSY, busy.reason());
    assertFalse(busy.documentSent());
    assertEquals(Reason.INVALID_RESPONSE, other.reason());
    assertTrue(other.documentSent(), "どう扱われたか分からないので、文書を送った扱い");
    assertTrue(other.getMessage().contains("500"), other.getMessage());
  }

  @Test
  void 転送には従わない() {
    fake.respond(request -> FakeIppPrinter.Reply.raw(
        302, new byte[0], Map.of("Location", "http://127.0.0.1:" + fake.address().port() + "/other")));

    PrintException error = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));

    assertEquals(Reason.INVALID_RESPONSE, error.reason());
    assertEquals(List.of("/ipp/print"), fake.received().stream().map(FakeIppPrinter.Received::path).toList());
  }

  @Test
  void ホストにポートやパスを混ぜた送り先は作れず_ほかのポートやパスへ送らない() {
    try (FakeIppPrinter other = FakeIppPrinter.start()) {
      String host = "127.0.0.1:" + other.address().port() + "/other?";

      assertThrows(IllegalArgumentException.class, () -> {
        PrinterAddress hostile = new PrinterAddress(PrintProtocol.IPP, host, fake.address().port(), "/ipp/print", false);
        new IppPrinter(hostile, IppPrinterPrintTest.SETTINGS).print(IppPrinterPrintTest.PDF);
      });

      assertEquals(List.of(), other.received());
      assertEquals(List.of(), fake.received());
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  @Test
  void 閉じたポートには_UNREACHABLE_で文書は送っていない() throws IOException {
    try (ClosedPort port = new ClosedPort()) {
      IppPrinter closed = new IppPrinter(
          PrinterAddress.parse("ipp://127.0.0.1:" + port.port() + "/ipp/print"), IppPrinterPrintTest.SETTINGS);

      PrintException error = assertThrows(PrintException.class, () -> closed.print(IppPrinterPrintTest.PDF));

      assertEquals(Reason.UNREACHABLE, error.reason());
      assertFalse(error.documentSent());
    }
  }

  @Test
  void 応答しないプリンタは_TIMEOUT_で_Print_Job_なら文書を送った扱い() {
    fake.respond(request -> FakeIppPrinter.Reply.hang());
    IppPrinter slow = new IppPrinter(fake.address(), PrintSettings.builder()
        .connectTimeout(Duration.ofSeconds(10))
        .responseTimeout(SHORT_RESPONSE_TIMEOUT)
        .build());

    PrintException print = assertThrows(PrintException.class, () -> slow.print(IppPrinterPrintTest.PDF));
    PrintException status = assertThrows(PrintException.class, slow::status);

    assertEquals(Reason.TIMEOUT, print.reason());
    assertTrue(print.documentSent());
    assertEquals(Reason.TIMEOUT, status.reason());
    assertFalse(status.documentSent());
  }

  @Test
  void 中断されたスレッドでは送らずに_文書を送っていない扱いにし_中断の印は残す() throws InterruptedException {
    List<PrintException> errors = new ArrayList<>();
    List<Boolean> stillInterrupted = new ArrayList<>();
    for (int attempt = 0; attempt < 20; attempt++) {
      Thread.currentThread().interrupt();
      try {
        errors.add(assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF)));
        stillInterrupted.add(Thread.currentThread().isInterrupted());
        errors.add(assertThrows(PrintException.class, printer::status));
        stillInterrupted.add(Thread.currentThread().isInterrupted());
      } finally {
        Thread.interrupted();
      }
    }
    // 送っていれば、テスト用のプリンタが受け取るまでの時間を置いてから確かめる。
    Thread.sleep(200);

    for (PrintException error : errors) {
      assertEquals(Reason.CONNECTION_LOST, error.reason());
      assertFalse(error.documentSent(), error.getMessage());
    }
    assertFalse(stillInterrupted.contains(false), "中断の印が消えた");
    assertEquals(List.of(), fake.received());
  }

  @Test
  void 応答の本文が届かなければ_接続と応答の待ち時間を足した時間で_TIMEOUT() {
    fake.respond(request -> FakeIppPrinter.Reply.stallAfterHeaders());
    IppPrinter slow = new IppPrinter(fake.address(), PrintSettings.builder()
        .connectTimeout(Duration.ofSeconds(1))
        .responseTimeout(SHORT_RESPONSE_TIMEOUT)
        .build());

    long start = System.nanoTime();
    PrintException print = assertTimeoutPreemptively(Duration.ofSeconds(20),
        () -> assertThrows(PrintException.class, () -> slow.print(IppPrinterPrintTest.PDF)));
    Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

    assertEquals(Reason.TIMEOUT, print.reason());
    assertTrue(print.documentSent());
    assertTrue(elapsed.compareTo(Duration.ofSeconds(10)) < 0, "待ちすぎ：" + elapsed);
  }

  @Test
  void NetworkPrinter_of_に渡した待ち時間で_応答しないプリンタを諦める() {
    fake.respond(request -> FakeIppPrinter.Reply.hang());
    NetworkPrinter slow = NetworkPrinter.of(fake.address().uri(), PrintSettings.builder()
        .connectTimeout(Duration.ofSeconds(10))
        .responseTimeout(SHORT_RESPONSE_TIMEOUT)
        .build());

    long start = System.nanoTime();
    PrintException error = assertThrows(PrintException.class, slow::status);
    Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

    assertEquals(Reason.TIMEOUT, error.reason());
    // 既定の設定（応答 30 秒）ではなく、渡した 300 ミリ秒で諦める。
    assertTrue(elapsed.compareTo(Duration.ofSeconds(10)) < 0, "待ちすぎ：" + elapsed);
  }

  @Test
  void IPP_でない本文は_INVALID_RESPONSE() {
    fake.respond(request -> FakeIppPrinter.Reply.raw(
        200, "<html>printer</html>".getBytes(StandardCharsets.UTF_8), Map.of("Content-Type", "text/html")));

    PrintException print = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));
    PrintException status = assertThrows(PrintException.class, printer::status);

    assertEquals(Reason.INVALID_RESPONSE, print.reason());
    assertTrue(print.documentSent());
    assertEquals(Reason.INVALID_RESPONSE, status.reason());
    assertFalse(status.documentSent());
  }

  @Test
  void 大きすぎる応答は読むのをやめて_INVALID_RESPONSE_で_Print_Job_なら文書は送った扱い() {
    byte[] huge = new byte[IppTransport.MAX_RESPONSE_BYTES + 1];
    fake.respond(request -> FakeIppPrinter.Reply.raw(200, huge, Map.of("Content-Type", "application/ipp")));

    PrintException status = assertThrows(PrintException.class, printer::status);
    PrintException print = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));

    assertEquals(Reason.INVALID_RESPONSE, status.reason());
    assertFalse(status.documentSent());
    assertEquals(Reason.INVALID_RESPONSE, print.reason());
    assertTrue(print.documentSent());
  }

  @Test
  void 上限ちょうどの応答は読む() {
    fake.respond(request -> {
      byte[] valid = IppEncoder.encode(FakeIppPrinter.success(request));
      byte[] padded = new byte[IppTransport.MAX_RESPONSE_BYTES];
      System.arraycopy(valid, 0, padded, 0, valid.length);
      return FakeIppPrinter.Reply.raw(200, padded, Map.of("Content-Type", "application/ipp"));
    });

    printer.status();
  }

  @Test
  void ipps_は_HTTPS_でつなぐ() {
    // テスト用のプリンタは HTTP だけを話すので、TLS の接続に失敗する。HTTP で送り直さず、TLS の失敗と分かる説明にする。
    PrinterAddress address = PrinterAddress.parse("ipps://127.0.0.1:" + fake.address().port() + "/ipp/print");
    IppPrinter secure = new IppPrinter(address, IppPrinterPrintTest.SETTINGS);

    PrintException error = assertThrows(PrintException.class, () -> secure.print(IppPrinterPrintTest.PDF));

    assertTrue(fake.received().isEmpty());
    // TLS の取り決めの途中か後かを例外の型で見分けられないので、Print-Job では文書を送った扱いにする。
    assertEquals(Reason.CONNECTION_LOST, error.reason(), String.valueOf(error.getCause()));
    assertTrue(error.documentSent());
    assertTrue(error.getMessage().contains("TLS"), error.getMessage());
    assertTrue(error.getMessage().contains("ipps://127.0.0.1:"), error.getMessage());
  }
}
