package example.businessapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import example.businessapp.forms.PdfRenderer;
import java.nio.file.Path;
import org.apache.commons.logging.LogFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * API の確認。PDF を作る確認は、書体のフォルダ（business-app.fonts-dir、環境変数 PAPERLOOM_FONTS）に
 * 書体がそろっているときだけ行う。
 */
@SpringBootTest(properties = "business-app.simulation-interval-ms=600000")
@AutoConfigureMockMvc
class ApiTest {

  /**
   * 作業用のフォルダ（ラベルの設定の写し）は、このテストだけのものを使う。既定のフォルダ（一時フォルダの
   * paperloom-business-app）は起動中の開発用のサーバも使うので、テストが消したり書き換えたりしてしまうため。
   */
  @TempDir static Path workDir;

  @DynamicPropertySource
  static void separateWorkDir(DynamicPropertyRegistry registry) {
    registry.add("business-app.work-dir", () -> workDir.toString());
  }

  @Autowired MockMvcTester mvc;
  @Autowired AppProperties properties;
  @Autowired PdfRenderer renderer;

  @Test
  void 作業用のフォルダは起動中のサーバと分ける() {
    Path shared = Path.of(System.getProperty("java.io.tmpdir"), "paperloom-business-app").toAbsolutePath().normalize();
    assertThat(properties.workDir()).isNotEqualTo(shared).isEqualTo(workDir.toAbsolutePath().normalize());
  }

  @Test
  void 帳票の置き場を配信する() {
    assertThat(mvc.get().uri("/forms/catalog.json")).hasStatusOk()
        .bodyJson().extractingPath("$.forms[0].id").isEqualTo("itemLabel");
    assertThat(mvc.get().uri("/forms/../backend/pom.xml")).hasStatus4xxClientError();
  }

  @Test
  void 製造指図の一覧と工程管理票の印字データ() {
    assertThat(mvc.get().uri("/api/mes/state")).hasStatusOk()
        .bodyJson().extractingPath("$.orders[0].current.seq").isEqualTo(70);
    assertThat(mvc.get().uri("/api/mes/orders/MO-2612-0418/traveler")).hasStatusOk()
        .bodyJson().extractingPath("$.definitionFile").isEqualTo("definitions/process-traveler-v2.json");
    assertThat(mvc.get().uri("/api/mes/orders/MO-2612-0418/instruction?op=all")).hasStatusOk()
        .bodyJson().extractingPath("$.records.length()").isEqualTo(12);
    assertThat(mvc.get().uri("/api/mes/orders/NONE/traveler")).hasStatus(404)
        .bodyJson().extractingPath("$.detail").isEqualTo("製造指図 NONE がありません");
  }

  @Test
  void 実績を進めると現在の工程の印字データが変わる() {
    assertThat(mvc.post().uri("/api/mes/reset")).hasStatusOk();
    for (int count = 0; count < 5; count++) {
      assertThat(mvc.post().uri("/api/mes/orders/MO-2612-0418/advance")).hasStatusOk();
    }
    assertThat(mvc.get().uri("/api/mes/orders/MO-2612-0418/instruction")).hasStatusOk()
        .bodyJson().extractingPath("$.operation.seq").isEqualTo(80);
    assertThat(mvc.post().uri("/api/mes/reset")).hasStatusOk();
  }

  @Test
  void 工程の_QR_の工程番号が大きすぎるときも_QR_ではないと知らせる() {
    assertThat(mvc.get().uri("/api/mes/scan.pdf?code=OP:MO-2612-0418:99999999999")).hasStatus(400)
        .bodyJson().extractingPath("$.detail").isEqualTo("工程の QR ではありません: OP:MO-2612-0418:99999999999");
  }

  @Test
  void API_に届く前の誤りも_画面に出せる文を付けて返す() {
    MvcTestResult unreadable = mvc.post().uri("/api/mes/simulation")
        .contentType(MediaType.APPLICATION_JSON).content("{").exchange();
    assertProblem(unreadable, 400, "要求の本文を読めません");
    assertProblem(mvc.post().uri("/api/mes/simulation").contentType(MediaType.TEXT_PLAIN).content("x").exchange(),
        415, "本文の形式");
    MvcTestResult wrongMethod = mvc.patch().uri("/api/mes/reset").exchange();
    assertProblem(wrongMethod, 405, "PATCH");
    assertThat(wrongMethod).headers().hasValue("Allow", "POST");
    assertProblem(mvc.get().uri("/api/nope").exchange(), 404, "/api/nope");
  }

  private static void assertProblem(MvcTestResult result, int status, String detail) {
    assertThat(result).hasStatus(status).hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
        .bodyJson().extractingPath("$.detail").asString().contains(detail);
  }

  @Test
  void ラベルは得意先ごとの帳票定義と印字データを返す() {
    assertThat(mvc.get().uri("/api/labels/shipments/S-26120503")).hasStatusOk()
        .bodyJson().extractingPath("$.groups[*].formId").asArray()
        .containsExactly("customerB_foodCase", "customerB_case");
    assertThat(mvc.post().uri("/api/labels/setup/customer-e")).hasStatusOk()
        .bodyJson().extractingPath("$.lastReloadRefused").isEqualTo(false);
    assertThat(mvc.get().uri("/api/labels/shipments/S-26120506")).hasStatusOk()
        .bodyJson().extractingPath("$.labels[0].formId").isEqualTo("customerE_partsTag");
    assertThat(mvc.post().uri("/api/labels/setup/broken")).hasStatusOk()
        .bodyJson().extractingPath("$.lastReloadRefused").isEqualTo(true);
    assertThat(mvc.post().uri("/api/labels/setup/reset")).hasStatusOk()
        .bodyJson().extractingPath("$.stage").isEqualTo("INITIAL");
  }

  @Test
  void 得意先_E_を足す操作は2回送っても1回分だけ足す() {
    assertThat(mvc.post().uri("/api/labels/setup/reset")).hasStatusOk();
    assertThat(mvc.post().uri("/api/labels/setup/customer-e")).hasStatusOk();
    // 2回目（ボタンの2回押しなど）は何も足さない。マスタの行が重なると、読み直しが断られ続けるため。
    MvcTestResult again = mvc.post().uri("/api/labels/setup/customer-e").exchange();
    assertThat(again).hasStatusOk()
        .bodyJson().extractingPath("$.assignments[?(@.customer == 'E005')]").asArray().hasSize(1);
    assertThat(again).bodyJson().extractingPath("$.lastReloadRefused").isEqualTo(false);
    assertThat(again).bodyJson().extractingPath("$.problems[?(@.error == true)]").asArray().isEmpty();
    assertThat(mvc.get().uri("/api/labels/shipments/S-26120506")).hasStatusOk()
        .bodyJson().extractingPath("$.labels[0].formId").isEqualTo("customerE_partsTag");
    // 誤りのある帳票定義を置く操作も、2回送ってよい。読み直しは帳票定義の誤りのために断られる。
    for (int count = 0; count < 2; count++) {
      MvcTestResult broken = mvc.post().uri("/api/labels/setup/broken").exchange();
      assertThat(broken).hasStatusOk().bodyJson().extractingPath("$.stage").isEqualTo("BROKEN_ADDED");
      assertThat(broken).bodyJson().extractingPath("$.lastReloadRefused").isEqualTo(true);
    }
    assertThat(mvc.post().uri("/api/labels/setup/reset")).hasStatusOk()
        .bodyJson().extractingPath("$.assignments[?(@.customer == 'E005')]").asArray().isEmpty();
  }

  @Test
  void 得意先_E_を足す前には誤りのある帳票定義を置けない() {
    assertThat(mvc.post().uri("/api/labels/setup/reset")).hasStatusOk();
    assertThat(mvc.post().uri("/api/labels/setup/broken")).hasStatus(409)
        .bodyJson().extractingPath("$.detail").asString().contains("得意先 E");
    assertThat(mvc.get().uri("/api/labels/setup")).hasStatusOk()
        .bodyJson().extractingPath("$.stage").isEqualTo("INITIAL");
  }

  @Test
  void PDFBox_が書体を読むたびに出す警告はログに出さない() {
    // PDFBox は commons-logging に書き、Spring Boot では Logback に届く。java.util.logging の設定は届かない。
    var log = LogFactory.getLog("org.apache.fontbox.ttf.CmapSubtable");
    assertThat(log.isWarnEnabled()).isFalse();
    assertThat(log.isErrorEnabled()).isTrue();
  }

  @Test
  void サーバで_PDF_を作る() {
    assumeTrue(renderer.unavailableReason().isEmpty(), "書体がそろっていないので省略");
    for (String uri : new String[] {
      "/api/samples/pdf?form=deliveryNote&dataset=long",
      "/api/mes/orders/MO-2612-0418/work-pack.pdf",
      "/api/mes/scan.pdf?code=OP:MO-2612-0418:80",
      "/api/labels/shipments/S-26120505/labels.pdf",
    }) {
      assertThat(mvc.get().uri(uri)).as(uri).hasStatusOk().hasContentType(MediaType.APPLICATION_PDF)
          .body().satisfies(body -> assertThat(new String(body, 0, 5)).isEqualTo("%PDF-"));
    }
  }
}
