package dev.paperloom.print.ipp;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import dev.paperloom.print.IppPrinter;
import dev.paperloom.print.PrintDocument;
import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintException.Reason;
import dev.paperloom.print.PrintReceipt;
import dev.paperloom.print.PrintSettings;
import dev.paperloom.print.PrinterState;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

/**
 * ipps（HTTPS）で送るとき、JVM がプリンタの証明書とホスト名を確かめること。証明書を信頼できないときは、文書を送らずに
 * UNREACHABLE になる（IppPrinter の説明のとおり）。
 *
 * <p>自己署名の証明書は、テストのたびに JDK の keytool で一時フォルダに作る（鍵をリポジトリに置かないため）。作るのは
 * クラスで1度だけにして、テストの時間を短くする。
 */
class IppsPrinterTest {

  /** 鍵の保管庫のパスワード。テストの間だけ一時フォルダに置く、使い捨ての鍵のもの。 */
  static final char[] PASSWORD = "paperloom-test".toCharArray();

  /** keytool が終わるのを待つ時間。普通は 1〜2 秒で終わるので、止まったときだけ失敗させる余裕を持たせる。 */
  static final long KEYTOOL_TIMEOUT_SECONDS = 60;

  static final PrintSettings DEFAULT_TLS = PrintSettings.builder()
      .connectTimeout(Duration.ofSeconds(10))
      .responseTimeout(Duration.ofSeconds(5))
      .build();

  @TempDir static Path keys;

  /** 送り先の 127.0.0.1 を名前（SAN）に持つ証明書。 */
  static KeyStore matching;

  /** 名前が送り先と合わない（printer.invalid の）証明書。 */
  static KeyStore mismatching;

  FakeIppPrinter fake;

  @BeforeAll
  static void createCertificates() throws Exception {
    matching = generate("matching", "ip:127.0.0.1");
    mismatching = generate("mismatching", "dns:printer.invalid");
  }

  @AfterEach
  void stop() {
    if (fake != null) {
      fake.close();
    }
  }

  @Test
  void 証明書を信頼する_SSLContext_を渡せば_ipps_で送れて文書がそのまま届く() throws Exception {
    fake = FakeIppPrinter.startHttps(serverContext(matching));
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.success(request, IppPrinterPrintTest.job(3, 5, "job-printing"))));
    IppPrinter printer = new IppPrinter(fake.address(), trusting(matching));
    byte[] data = new byte[100_000];
    new Random(2).nextBytes(data);

    PrintReceipt receipt = printer.print(PrintDocument.pdf(data));

    assertTrue(fake.address().secure());
    assertEquals(3, receipt.job().orElseThrow().id());
    assertArrayEquals(data, fake.last().document());
    assertEquals(fake.address().uri(),
        fake.last().request().attribute(IppTag.OPERATION_ATTRIBUTES, "printer-uri").orElseThrow().texts().get(0));
  }

  @Test
  void 証明書を信頼する_SSLContext_を渡せば_status_も問い合わせられる() throws Exception {
    fake = FakeIppPrinter.startHttps(serverContext(matching));
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.success(request,
        new IppGroup(IppTag.PRINTER_ATTRIBUTES, List.of(IppAttribute.of("printer-state", IppValue.enumValue(3)))))));
    IppPrinter printer = new IppPrinter(fake.address(), trusting(matching));

    assertEquals(PrinterState.IDLE, printer.status().state());
  }

  @Test
  void 既定の設定では自己署名の証明書を信頼せず_文書を送らずに_UNREACHABLE() throws Exception {
    fake = FakeIppPrinter.startHttps(serverContext(matching));
    IppPrinter printer = new IppPrinter(fake.address(), DEFAULT_TLS);

    assertNotSent(() -> printer.print(IppPrinterPrintTest.PDF));
    assertNotSent(printer::status);
  }

  @Test
  void 信頼する証明書でも名前が送り先と合わなければ_文書を送らずに_UNREACHABLE() throws Exception {
    fake = FakeIppPrinter.startHttps(serverContext(mismatching));
    IppPrinter printer = new IppPrinter(fake.address(), trusting(mismatching));

    assertNotSent(() -> printer.print(IppPrinterPrintTest.PDF));
  }

  @Test
  void 渡した_SSLContext_が信頼するのとは別の証明書なら_文書を送らずに_UNREACHABLE() throws Exception {
    // 自己署名の証明書を1つ信頼させても、ほかの自己署名の証明書まで通すわけではないことを確かめる。
    fake = FakeIppPrinter.startHttps(serverContext(matching));
    IppPrinter printer = new IppPrinter(fake.address(), trusting(mismatching));

    assertNotSent(() -> printer.print(IppPrinterPrintTest.PDF));
  }

  private void assertNotSent(Executable action) {
    PrintException error = assertThrows(PrintException.class, action);
    assertEquals(Reason.UNREACHABLE, error.reason(), error.getMessage());
    assertFalse(error.documentSent());
    assertTrue(error.getMessage().contains("SSLContext"), error.getMessage());
    assertEquals(List.of(), fake.received());
  }

  /** プリンタの側：保管庫の鍵と証明書で TLS を受ける。 */
  private static SSLContext serverContext(KeyStore store) throws GeneralSecurityException {
    KeyManagerFactory keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
    keyManagers.init(store, PASSWORD);
    SSLContext context = SSLContext.getInstance("TLS");
    context.init(keyManagers.getKeyManagers(), null, null);
    return context;
  }

  /**
   * 送る側：その証明書だけを信頼する設定。鍵の入った項目は信頼する証明書として扱われないので、証明書だけを
   * 別の保管庫に入れ直す。
   */
  private static PrintSettings trusting(KeyStore store) throws Exception {
    KeyStore trusted = KeyStore.getInstance(KeyStore.getDefaultType());
    trusted.load(null, null);
    trusted.setCertificateEntry("printer", store.getCertificate("printer"));
    TrustManagerFactory trustManagers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
    trustManagers.init(trusted);
    SSLContext context = SSLContext.getInstance("TLS");
    context.init(null, trustManagers.getTrustManagers(), null);
    return PrintSettings.builder()
        .connectTimeout(DEFAULT_TLS.connectTimeout())
        .responseTimeout(DEFAULT_TLS.responseTimeout())
        .sslContext(context)
        .build();
  }

  /** keytool で自己署名の証明書と鍵を作り、保管庫を読む。EC の鍵にするのは、RSA より作るのが速いため。 */
  private static KeyStore generate(String name, String subjectAlternativeName) throws Exception {
    Path file = keys.resolve(name + ".p12");
    Process process = new ProcessBuilder(keytool().toString(),
        "-genkeypair", "-alias", "printer", "-keyalg", "EC", "-groupname", "secp256r1",
        "-dname", "CN=paperloom-test-printer", "-ext", "san=" + subjectAlternativeName, "-validity", "2",
        "-storetype", "PKCS12", "-keystore", file.toString(),
        "-storepass", new String(PASSWORD), "-keypass", new String(PASSWORD))
        .redirectErrorStream(true)
        .start();
    String output = readAll(process.getInputStream());
    if (!process.waitFor(KEYTOOL_TIMEOUT_SECONDS, TimeUnit.SECONDS) || process.exitValue() != 0) {
      process.destroyForcibly();
      fail("keytool で証明書を作れませんでした：" + output);
    }
    KeyStore store = KeyStore.getInstance("PKCS12");
    try (InputStream in = Files.newInputStream(file)) {
      store.load(in, PASSWORD);
    }
    return store;
  }

  /** テストを動かしている JDK の keytool。見つからなければ飛ばさずに失敗させる（飛ばしたテストは CI で失敗にするため）。 */
  private static Path keytool() {
    boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows");
    Path path = Path.of(System.getProperty("java.home"), "bin", windows ? "keytool.exe" : "keytool");
    if (!Files.isExecutable(path)) {
      fail("JDK の keytool が見つかりません（ipps のテストで自己署名の証明書を作るのに使います）：" + path);
    }
    return path;
  }

  private static String readAll(InputStream in) throws IOException {
    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
  }
}
