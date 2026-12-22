package example.businessapp.printing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import example.businessapp.forms.PdfRenderer;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * プリンタへ直接送る API の確認。実機の代わりに、テストの中に Raw の模擬のプリンタ（label）を立て、
 * 何も待ち受けていないポートのプリンタ（offline）と一緒に設定する。
 *
 * <p>PDF を作って送る確認は、書体がそろっているときだけ行う（ApiTest と同じ）。
 */
@SpringBootTest(properties = "business-app.simulation-interval-ms=600000")
@AutoConfigureMockMvc
class PrintingApiTest {

  /** 届いた文書を待つ時間。Raw の送信は、プリンタが受け取り終えて閉じてから戻るので、普通はすぐ届いている。 */
  private static final long RECEIVE_TIMEOUT_SECONDS = 5;

  /** 届かないことを確かめるときに待つ時間。 */
  private static final long NOTHING_TIMEOUT_MILLIS = 300;

  private static final String SAMPLE = "/api/samples/print?form=deliveryNote&dataset=long";

  private static final FakeRawPrinter LABEL = FakeRawPrinter.start();

  /** つながらないプリンタ（offline）のポート。テストが終わるまで押さえておく（FakeRawPrinter#reserveClosedPort）。 */
  private static final Socket OFFLINE = FakeRawPrinter.reserveClosedPort();

  /** 作業用のフォルダは、このテストだけのものを使う（ApiTest と同じ理由）。 */
  @TempDir static Path workDir;

  @DynamicPropertySource
  static void printers(DynamicPropertyRegistry registry) {
    registry.add("business-app.work-dir", () -> workDir.toString());
    registry.add("business-app.printers[0].name", () -> "label");
    registry.add("business-app.printers[0].uri", LABEL::uri);
    registry.add("business-app.printers[1].name", () -> "offline");
    registry.add("business-app.printers[1].uri", () -> "socket://127.0.0.1:" + OFFLINE.getLocalPort());
  }

  @AfterAll
  static void stopPrinter() throws IOException {
    LABEL.close();
    OFFLINE.close();
  }

  @Autowired MockMvcTester mvc;
  @Autowired PdfRenderer renderer;

  @BeforeEach
  void forgetReceived() {
    LABEL.clear();
  }

  private void assumeFonts() {
    assumeTrue(renderer.unavailableReason().isEmpty(), "書体がそろっていないので省略");
  }

  private void assertReceivedPdf() throws InterruptedException {
    byte[] received = LABEL.next(RECEIVE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    assertThat(received).as("模擬のプリンタが受け取った文書").isNotNull();
    assertThat(new String(Arrays.copyOf(received, 5), StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
  }

  private void assertNothingReceived() throws InterruptedException {
    assertThat(LABEL.next(NOTHING_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)).isNull();
  }

  @Test
  void プリンタの一覧は名前と送り方だけを返しURIは返さない() {
    MvcTestResult result = mvc.get().uri("/api/printers").exchange();
    assertThat(result).hasStatusOk().bodyJson().extractingPath("$[*].name").asArray()
        .containsExactly("label", "offline");
    assertThat(result).bodyJson().extractingPath("$[0].protocol").isEqualTo("RAW");
    assertThat(result).body().asString().doesNotContain("127.0.0.1").doesNotContain("socket");
  }

  @Test
  void Raw_のプリンタの状態は接続できることだけが分かる() {
    MvcTestResult result = mvc.get().uri("/api/printers/label/status").exchange();
    assertThat(result).hasStatusOk().bodyJson().extractingPath("$.state").isEqualTo("UNKNOWN");
    assertThat(result).bodyJson().extractingPath("$.acceptingJobs").isEqualTo(true);
    assertThat(result).bodyJson().extractingPath("$.documentFormats").asArray().isEmpty();
  }

  @Test
  void 設定していないプリンタは見つからない() {
    assertThat(mvc.get().uri("/api/printers/nowhere/status")).hasStatus(404)
        .bodyJson().extractingPath("$.detail").asString().contains("プリンタ nowhere は設定されていません");
    assertThat(mvc.post().uri(SAMPLE + "&printer=nowhere")).hasStatus(404);
    assertThat(mvc.post().uri("/api/mes/scan/print?code=OP:MO-2612-0418:80&printer=nowhere")).hasStatus(404);
  }

  @Test
  void つながらないプリンタの状態は_502_で理由を返す() {
    MvcTestResult result = mvc.get().uri("/api/printers/offline/status").exchange();
    assertThat(result).hasStatus(502).bodyJson().extractingPath("$.title").isEqualTo("プリンタへ送れませんでした");
    assertThat(result).bodyJson().extractingPath("$.reason").isEqualTo("UNREACHABLE");
    assertThat(result).bodyJson().extractingPath("$.documentSent").isEqualTo(false);
  }

  @Test
  void 送れなかった理由の文にプリンタのアドレスを出さない() {
    // 一覧で URI を隠しても、誤りの文に出ては意味がない。ライブラリの文（URI を含む）は、サーバのログにだけ残す。
    MvcTestResult result = mvc.get().uri("/api/printers/offline/status").exchange();
    assertThat(result).hasStatus(502).bodyJson().extractingPath("$.detail").asString()
        .isEqualTo("プリンタに接続できません。電源とネットワークを確かめてください。")
        .doesNotContain("127.0.0.1", "socket");
  }

  @Test
  void 部数の誤りは_400_で断り_何も送らない() throws InterruptedException {
    assertThat(mvc.post().uri(SAMPLE + "&printer=label&copies=0")).hasStatus(400);
    assertNothingReceived();
  }

  @Test
  void プリンタへ送る_API_は_GET_では受け付けない() throws InterruptedException {
    // GET で受け付けると、リンクや画像のタグ（<img src=…>）を開いただけで印刷されてしまう。
    assertThat(mvc.get().uri(SAMPLE + "&printer=label")).hasStatus(405);
    assertThat(mvc.get().uri("/api/mes/scan/print?code=OP:MO-2612-0418:80&printer=label")).hasStatus(405);
    assertNothingReceived();
  }

  @Test
  void ほかのサイトのページからの送信は_403_で断り_何も送らない() throws InterruptedException {
    // ほかのサイトのページに置いた <form method=post action="http://…/api/samples/print?…"> から送られた場合。
    // ブラウザが Sec-Fetch-Site: cross-site を付ける。
    MvcTestResult result = mvc.post().uri(SAMPLE + "&printer=label").header("Sec-Fetch-Site", "cross-site").exchange();
    assertThat(result).hasStatus(403).bodyJson().extractingPath("$.detail").asString().isNotBlank();
    assertThat(mvc.post().uri("/api/mes/scan/print?code=OP:MO-2612-0418:80&printer=label")
        .header("Sec-Fetch-Site", "cross-site")).hasStatus(403);
    assertNothingReceived();
  }

  @Test
  void 同じサイトの画面や_ヘッダを付けない端末からの送信は受け付ける() throws InterruptedException {
    assumeFonts();
    for (String site : new String[] {null, "same-origin", "same-site", "none"}) {
      var request = mvc.post().uri(SAMPLE + "&printer=label");
      if (site != null) {
        request = request.header("Sec-Fetch-Site", site);
      }
      assertThat(request).as("Sec-Fetch-Site: " + site).hasStatusOk();
      assertReceivedPdf();
    }
  }

  @Test
  void Sec_Fetch_Site_がなくても_Origin_がほかのサイトなら_403_で断り_何も送らない() throws InterruptedException {
    // 平文の HTTP で社内のアドレス（localhost 以外）を開くと、ブラウザは Sec-Fetch-Site を付けず、Origin だけを付ける。
    // null は、file: で開いたページや、出どころを隠したページ（sandbox の iframe など）から送られたとき。
    for (String origin : new String[] {
      "http://other.example", "http://192.168.1.10:9000", "http://192.168.1.11:8080", "https://192.168.1.10:8080", "null",
    }) {
      assertThat(mvc.post().uri("http://192.168.1.10:8080" + SAMPLE + "&printer=label").header("Origin", origin))
          .as("Origin: " + origin).hasStatus(403);
    }
    assertNothingReceived();
  }

  @Test
  void Sec_Fetch_Site_がなくても_Origin_が要求の宛先と同じなら受け付ける() {
    // 2つ目は、開発用のサーバ（Vite）を LAN のアドレスで開いたとき。中継しても Host は 5173 番のまま届く。
    for (String origin : new String[] {"http://192.168.1.10:8080", "http://192.168.1.10:5173", "http://intranet"}) {
      assertThat(mvc.post().uri(origin + "/api/mes/reset").header("Origin", origin)).as("Origin: " + origin).hasStatusOk();
    }
  }

  @Test
  void 読むだけの要求はほかのサイトからでも断らない() {
    assertThat(mvc.get().uri("/api/printers").header("Sec-Fetch-Site", "cross-site")).hasStatusOk();
    assertThat(mvc.get().uri("/api/printers").header("Origin", "http://other.example")).hasStatusOk();
  }

  @Test
  void 必要な指定がないときは_400_で指定の名前を返し_何も送らない() throws InterruptedException {
    MvcTestResult result = mvc.post().uri(SAMPLE).exchange();
    assertThat(result).hasStatus(400).bodyJson().extractingPath("$.title").isEqualTo("指定に誤りがあります");
    assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("printer");
    assertThat(mvc.post().uri("/api/mes/scan/print?printer=label")).hasStatus(400)
        .bodyJson().extractingPath("$.detail").asString().contains("code");
    assertNothingReceived();
  }

  @Test
  void 指定の形が誤っているときは_400_で指定の名前を返し_何も送らない() throws InterruptedException {
    MvcTestResult result = mvc.post().uri(SAMPLE + "&printer=label&copies=abc").exchange();
    assertThat(result).hasStatus(400).bodyJson().extractingPath("$.title").isEqualTo("指定に誤りがあります");
    assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("copies", "abc");
    assertNothingReceived();
  }

  @Test
  void 飛ばすラベルの面の数が負なら_400_で断り_何も送らない() throws InterruptedException {
    // 画面で開く PDF も同じ。PDF を作るライブラリの断り（IllegalStateException）に任せると 409 になってしまう。
    assertThat(mvc.get().uri("/api/samples/pdf?form=binLabels&dataset=standard&labelSkip=-1")).hasStatus(400)
        .bodyJson().extractingPath("$.detail").asString().contains("labelSkip");
    assertThat(mvc.post().uri(SAMPLE + "&printer=label&labelSkip=-1")).hasStatus(400)
        .bodyJson().extractingPath("$.detail").asString().contains("labelSkip");
    assertNothingReceived();
  }

  @Test
  void 帳票の見本を_PDF_にしてプリンタへ送る() throws InterruptedException {
    assumeFonts();
    MvcTestResult result = mvc.post().uri(SAMPLE + "&printer=label").exchange();
    assertThat(result).hasStatusOk().bodyJson().extractingPath("$.printer").isEqualTo("label");
    // Raw ではジョブの番号が分からない。
    assertThat(result).bodyJson().extractingPath("$.jobId").isNull();
    assertThat(result).bodyJson().extractingPath("$.jobState").isNull();
    assertThat(result).bodyJson().extractingPath("$.ignoredAttributes").asArray().isEmpty();
    assertReceivedPdf();
  }

  @Test
  void 工程の_QR_を読んだら作業指示書をプリンタへ送る() throws InterruptedException {
    assumeFonts();
    assertThat(mvc.post().uri("/api/mes/scan/print?code=OP:MO-2612-0418:80&printer=label")).hasStatusOk()
        .bodyJson().extractingPath("$.printer").isEqualTo("label");
    assertReceivedPdf();
    assertThat(mvc.post().uri("/api/mes/scan/print?code=XX&printer=label")).hasStatus(400);
    assertNothingReceived();
  }

  @Test
  void つながらないプリンタへは送れず_文書は送っていないと返す() {
    assumeFonts();
    MvcTestResult result = mvc.post().uri(SAMPLE + "&printer=offline").exchange();
    assertThat(result).hasStatus(502).bodyJson().extractingPath("$.reason").isEqualTo("UNREACHABLE");
    assertThat(result).bodyJson().extractingPath("$.documentSent").isEqualTo(false);
  }

  @Test
  void Raw_のプリンタに2部を求めると黙って1部にせず断る() throws InterruptedException {
    assumeFonts();
    MvcTestResult result = mvc.post().uri(SAMPLE + "&printer=label&copies=2").exchange();
    // プリンタの都合（502）ではなく、この送り方では叶えられない要求なので 400。
    assertThat(result).hasStatus(400).bodyJson().extractingPath("$.reason").isEqualTo("UNSUPPORTED_OPTION");
    assertThat(result).bodyJson().extractingPath("$.documentSent").isEqualTo(false);
    assertNothingReceived();
  }
}
