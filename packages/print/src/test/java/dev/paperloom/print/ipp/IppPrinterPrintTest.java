package dev.paperloom.print.ipp;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.paperloom.print.IppPrinter;
import dev.paperloom.print.JobState;
import dev.paperloom.print.JobStatus;
import dev.paperloom.print.PrintDocument;
import dev.paperloom.print.PrintOptions;
import dev.paperloom.print.PrintReceipt;
import dev.paperloom.print.PrintSettings;
import dev.paperloom.print.PrinterAddress;
import java.io.IOException;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** IppPrinter.print：テスト用のプリンタに届く要求と、応答から作る記録。 */
class IppPrinterPrintTest {

  /** 遅い CI でも時間切れにならない設定（Windows ではループバックの接続を断られるまでに 1〜2 秒かかる）。 */
  static final PrintSettings SETTINGS = PrintSettings.builder()
      .connectTimeout(Duration.ofSeconds(10))
      .responseTimeout(Duration.ofSeconds(5))
      .build();

  static final PrintDocument PDF = PrintDocument.pdf("%PDF-1.7 test".getBytes());

  FakeIppPrinter fake;
  IppPrinter printer;

  @BeforeEach
  void start() throws IOException {
    fake = FakeIppPrinter.start();
    printer = new IppPrinter(fake.address(), SETTINGS);
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.success(request, job(42, 3, "none"))));
  }

  @AfterEach
  void stop() {
    fake.close();
  }

  /** ジョブの属性のグループ。 */
  static IppGroup job(int id, int state, String... reasons) {
    return new IppGroup(IppTag.JOB_ATTRIBUTES, List.of(
        IppAttribute.of("job-id", IppValue.integer(id)),
        IppAttribute.of("job-state", IppValue.enumValue(state)),
        new IppAttribute("job-state-reasons", List.of(reasons).stream().map(IppValue::keyword).toList())));
  }

  @Test
  void 受け付けたジョブの番号と状態を返し_理由の_none_は除く() {
    PrintReceipt receipt = printer.print(PDF);

    assertEquals(fake.address(), receipt.printer());
    assertEquals(Optional.of(new JobStatus(42, JobState.PENDING, List.of())), receipt.job());
    assertEquals(List.of(), receipt.ignoredAttributes());
  }

  @Test
  void HTTP_の_POST_でパスへ_Content_Length_を付けて送る() {
    printer.print(PDF);

    FakeIppPrinter.Received received = fake.last();
    assertEquals("POST", received.method());
    assertEquals("/ipp/print", received.path());
    assertEquals("application/ipp", received.headers().getFirst("Content-Type"));
    assertEquals(String.valueOf(received.bodyLength()), received.headers().getFirst("Content-Length"));
    assertNull(received.headers().getFirst("Transfer-Encoding"));
  }

  @Test
  void URI_に書いたパスへ_HTTP_1_1_で送り_版を上げようとしない() {
    PrinterAddress front = PrinterAddress.parse("ipp://127.0.0.1:" + fake.address().port() + "/printers/front");

    new IppPrinter(front, SETTINGS).print(PDF);

    FakeIppPrinter.Received received = fake.last();
    assertEquals("/printers/front", received.path());
    assertEquals(List.of(front.uri()),
        received.request().attribute(IppTag.OPERATION_ATTRIBUTES, "printer-uri").orElseThrow().texts());
    assertEquals("HTTP/1.1", received.protocol());
    assertNull(received.headers().getFirst("Upgrade"));
    assertNull(received.headers().getFirst("HTTP2-Settings"));
  }

  @Test
  void 操作の属性を決まった順に送り_指定がなければジョブの属性を送らない() {
    printer.print(PDF);

    IppMessage request = fake.last().request();
    assertEquals(IppOperation.PRINT_JOB, request.code());
    assertEquals(List.of(IppTag.OPERATION_ATTRIBUTES), request.groups().stream().map(IppGroup::tag).toList());
    assertEquals(
        List.of(
            IppAttribute.of("attributes-charset", IppValue.charset("utf-8")),
            IppAttribute.of("attributes-natural-language", IppValue.naturalLanguage("en")),
            IppAttribute.of("printer-uri", IppValue.uri(fake.address().uri())),
            IppAttribute.of("requesting-user-name", IppValue.name("paperloom")),
            IppAttribute.of("job-name", IppValue.name("Paperloom")),
            IppAttribute.of("document-format", IppValue.mimeMediaType("application/pdf"))),
        request.groups().get(0).attributes());
  }

  @Test
  void 文書のバイト列は属性の後ろにそのまま届く() {
    byte[] data = new byte[300_000];
    new Random(1).nextBytes(data);

    printer.print(PrintDocument.of(data, "image/pwg-raster"));

    assertArrayEquals(data, fake.last().document());
    assertEquals(List.of("image/pwg-raster"),
        fake.last().request().attribute(IppTag.OPERATION_ATTRIBUTES, "document-format").orElseThrow().texts());
  }

  @Test
  void 印刷の指定はそれぞれジョブの属性の型と値で届く() {
    PrintOptions options = PrintOptions.builder()
        .copies(3)
        .sides(PrintOptions.Sides.TWO_SIDED_SHORT_EDGE)
        .colorMode(PrintOptions.ColorMode.COLOR)
        .scaling(PrintOptions.Scaling.FIT)
        .mediaSizeMm(100.004, 49.996)
        .mediaSource("by-pass-tray")
        .jobName("ラベル")
        .userName("sato")
        .build();

    printer.print(PDF, options);

    IppMessage request = fake.last().request();
    assertEquals(
        List.of(
            IppAttribute.of("copies", IppValue.integer(3)),
            IppAttribute.of("sides", IppValue.keyword("two-sided-short-edge")),
            IppAttribute.of("print-color-mode", IppValue.keyword("color")),
            IppAttribute.of("print-scaling", IppValue.keyword("fit")),
            IppAttribute.of("media-col", IppValue.collection(
                IppAttribute.of("media-size", IppValue.collection(
                    IppAttribute.of("x-dimension", IppValue.integer(10000)),
                    IppAttribute.of("y-dimension", IppValue.integer(5000)))),
                IppAttribute.of("media-source", IppValue.keyword("by-pass-tray"))))),
        request.groups().get(1).attributes());
    assertEquals(IppTag.JOB_ATTRIBUTES, request.groups().get(1).tag());
    assertEquals(List.of("ラベル"), request.attribute(IppTag.OPERATION_ATTRIBUTES, "job-name").orElseThrow().texts());
    assertEquals(List.of("sato"),
        request.attribute(IppTag.OPERATION_ATTRIBUTES, "requesting-user-name").orElseThrow().texts());
  }

  @Test
  void 給紙口だけの指定は_media_size_のない_media_col_で届く() {
    printer.print(PDF, PrintOptions.builder().mediaSource("tray-1").build());

    assertEquals(
        IppAttribute.of("media-col", IppValue.collection(IppAttribute.of("media-source", IppValue.keyword("tray-1")))),
        fake.last().request().attribute(IppTag.JOB_ATTRIBUTES, "media-col").orElseThrow());
  }

  @Test
  void 用紙の名前は_media_で届く() {
    printer.print(PDF, PrintOptions.builder().mediaName("na_letter_8.5x11in").build());

    IppMessage request = fake.last().request();
    assertEquals(
        List.of("na_letter_8.5x11in"), request.attribute(IppTag.JOB_ATTRIBUTES, "media").orElseThrow().texts());
    assertTrue(request.attribute(IppTag.JOB_ATTRIBUTES, "media-col").isEmpty());
  }

  @Test
  void strict_のときだけ_ipp_attribute_fidelity_を付ける() {
    printer.print(PDF, PrintOptions.builder().strict(true).build());
    Optional<IppAttribute> strict = fidelity(fake.last().request());
    printer.print(PDF);
    Optional<IppAttribute> lenient = fidelity(fake.last().request());

    assertEquals(Optional.of(IppAttribute.of("ipp-attribute-fidelity", IppValue.bool(true))), strict);
    assertEquals(Optional.empty(), lenient);
  }

  private static Optional<IppAttribute> fidelity(IppMessage request) {
    return request.attribute(IppTag.OPERATION_ATTRIBUTES, "ipp-attribute-fidelity");
  }

  @Test
  void プリンタが無視した指定を_ignoredAttributes_で返す() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.response(request,
        IppStatus.SUCCESSFUL_OK_IGNORED_OR_SUBSTITUTED,
        new IppGroup(IppTag.UNSUPPORTED_ATTRIBUTES, List.of(
            IppAttribute.of("sides", new IppValue.Raw(IppTag.UNSUPPORTED, new byte[0])),
            IppAttribute.of("print-scaling", IppValue.keyword("fit")))),
        job(7, 5, "job-printing"))));

    PrintReceipt receipt = printer.print(PDF, PrintOptions.builder().sides(PrintOptions.Sides.ONE_SIDED).build());

    assertEquals(List.of("sides", "print-scaling"), receipt.ignoredAttributes());
    assertEquals(Optional.of(new JobStatus(7, JobState.PROCESSING, List.of("job-printing"))), receipt.job());
  }

  @Test
  void ジョブの状態のない成功の応答は印刷待ちとみなす() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.success(request,
        new IppGroup(IppTag.JOB_ATTRIBUTES, List.of(IppAttribute.of("job-id", IppValue.integer(5)))))));

    PrintReceipt receipt = printer.print(PDF);

    assertEquals(Optional.of(new JobStatus(5, JobState.PENDING, List.of())), receipt.job());
  }

  @Test
  void 版_2_0_に対応しないプリンタには_1_1_で送り直し_以後は_1_1_で送る() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(request.version() == IppMessage.VERSION_2_0
        ? FakeIppPrinter.response(request, IppStatus.SERVER_ERROR_VERSION_NOT_SUPPORTED)
        : FakeIppPrinter.success(request, job(1, 3, "none"))));

    printer.print(PDF);
    printer.print(PDF);
    printer.status();

    assertArrayEquals(PDF.data(), fake.received().get(0).document());
    assertArrayEquals(PDF.data(), fake.received().get(1).document(), "送り直した要求にも文書の全部が付く");
    List<IppMessage> requests = fake.received().stream().map(FakeIppPrinter.Received::request).toList();
    assertEquals(
        List.of(IppMessage.VERSION_2_0, IppMessage.VERSION_1_1, IppMessage.VERSION_1_1, IppMessage.VERSION_1_1),
        requests.stream().map(IppMessage::version).toList());
    List<Integer> ids = requests.stream().map(IppMessage::requestId).toList();
    for (int index = 0; index < ids.size(); index++) {
      assertTrue(ids.get(index) > (index == 0 ? 0 : ids.get(index - 1)), "要求の番号は正で増える：" + ids);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"connectTimeout", "responseTimeout", "closeWait"})
  void とても長い待ち時間でも送れて状態を問い合わせられる(String setting) {
    Duration forever = ChronoUnit.FOREVER.getDuration();
    PrintSettings.Builder builder = PrintSettings.builder()
        .connectTimeout(Duration.ofSeconds(10))
        .responseTimeout(Duration.ofSeconds(5));
    PrintSettings settings = switch (setting) {
      case "connectTimeout" -> builder.connectTimeout(forever).build();
      case "responseTimeout" -> builder.responseTimeout(forever).build();
      default -> builder.closeWait(forever).build();
    };
    IppPrinter patient = new IppPrinter(fake.address(), settings);

    PrintReceipt receipt = patient.print(PDF);
    patient.status();

    assertEquals(42, receipt.job().orElseThrow().id());
    assertEquals(2, fake.received().size());
  }

  @Test
  void 一つのプリンタを多くのスレッドから同時に使える() throws Exception {
    int threads = 16;
    int perThread = 4;
    byte[][] documents = new byte[threads][];
    for (int index = 0; index < threads; index++) {
      documents[index] = ("%PDF-1.7 thread " + index).getBytes();
    }
    CountDownLatch start = new CountDownLatch(1);
    List<Future<List<PrintReceipt>>> results = new ArrayList<>();
    try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
      for (int index = 0; index < threads; index++) {
        PrintDocument document = PrintDocument.pdf(documents[index]);
        results.add(executor.submit(() -> {
          start.await();
          List<PrintReceipt> receipts = new ArrayList<>();
          for (int count = 0; count < perThread; count++) {
            receipts.add(printer.print(document));
            printer.status();
          }
          return receipts;
        }));
      }
      start.countDown();
      for (Future<List<PrintReceipt>> result : results) {
        assertEquals(perThread, result.get(60, TimeUnit.SECONDS).size());
      }
    }

    List<FakeIppPrinter.Received> received = fake.received();
    assertEquals(threads * perThread * 2, received.size());
    assertEquals(received.size(),
        received.stream().map(request -> request.request().requestId()).distinct().count(), "要求の番号が重なった");
    for (byte[] document : documents) {
      assertEquals(perThread,
          received.stream().filter(request -> Arrays.equals(document, request.document())).count());
    }
  }

  @Test
  void JVM_の既定のプロキシを使わない() {
    ProxySelector original = ProxySelector.getDefault();
    AtomicInteger asked = new AtomicInteger();
    ProxySelector.setDefault(new ProxySelector() {
      @Override
      public List<Proxy> select(URI uri) {
        asked.incrementAndGet();
        return List.of(Proxy.NO_PROXY);
      }

      @Override
      public void connectFailed(URI uri, SocketAddress address, IOException error) {}
    });
    try {
      printer.print(PDF);
    } finally {
      ProxySelector.setDefault(original);
    }

    assertEquals(0, asked.get());
  }
}
