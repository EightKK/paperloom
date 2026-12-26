package example.businessapp.printing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import example.businessapp.forms.PdfRenderer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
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
 * プリンタへ送る PDF は strict で作り、描けない部品が1つでもあれば送らないこと。
 *
 * <p>画面で開く PDF（strict でない）は、描けない部品を空けたまま作れてしまう。プリンタへ送る経路で strict が
 * 抜けると、バーコードの欠けた帳票が黙って紙になる。それを API の応答と模擬のプリンタが受け取ったもので確かめる。
 *
 * <p>帳票の置き場は、本物（リポジトリの最上位の samples）を一時フォルダに写して、描けない部品を作るものを足して使う（公開済みの帳票定義は
 * 書き換えない）。
 *
 * <ul>
 *   <li>帳票の見本：部品棚ラベルに、EAN-8 にできない値（チェックディジットの誤り）の印字データ undrawable と、どの書体にもない文字の印字データ missing-glyph を足す
 *   <li>製造現場：作業指示書の写しの QR を EAN-8 に変える。工程の QR の中身（OP:指図:工程）は EAN-8 にできない
 * </ul>
 */
@SpringBootTest(properties = "business-app.simulation-interval-ms=600000")
@AutoConfigureMockMvc
class StrictPrintingApiTest {

  private static final long NOTHING_TIMEOUT_MILLIS = 300;

  private static final FakeRawPrinter LABEL = FakeRawPrinter.start();

  @TempDir static Path workDir;
  @TempDir static Path formsDir;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("business-app.work-dir", () -> workDir.toString());
    registry.add("business-app.forms-dir", () -> formsWithUndrawableParts(formsDir).toString());
    registry.add("business-app.printers[0].name", () -> "label");
    registry.add("business-app.printers[0].uri", LABEL::uri);
  }

  private static synchronized Path formsWithUndrawableParts(Path target) {
    if (Files.exists(target.resolve("catalog.json"))) {
      return target;
    }
    try {
      Path source = Path.of("..", "..", "..", "samples").toAbsolutePath().normalize();
      try (Stream<Path> files = Files.walk(source)) {
        for (Path file : files.toList()) {
          Path copy = target.resolve(source.relativize(file).toString());
          if (Files.isDirectory(file)) {
            Files.createDirectories(copy);
          } else {
            Files.copy(file, copy);
          }
        }
      }
      // 部品棚ラベルに、EAN-8 のチェックディジットが誤っている印字データを足す（正しくは 49123456）。
      Path binLabels = target.resolve("data/bin-labels.json");
      Files.writeString(target.resolve("data/bin-labels-undrawable.json"),
          Files.readString(binLabels).replace("\"49123456\"", "\"49123450\""));
      replace(target.resolve("catalog.json"), "\"file\": \"data/bin-labels.json\"",
          "\"file\": \"data/bin-labels.json\" }, { \"id\": \"undrawable\", \"name\": \"描けないバーコード\", "
              + "\"file\": \"data/bin-labels-undrawable.json\" }, { \"id\": \"missing-glyph\", \"name\": \"書体にない文字\", "
              + "\"file\": \"data/bin-labels-missing-glyph.json\"");
      Files.writeString(target.resolve("data/bin-labels-missing-glyph.json"),
          Files.readString(binLabels).replace("チップ抵抗", "チップ抵抗😀"));
      replace(target.resolve("definitions/work-instruction-v1.json"), "\"symbology\": \"qrcode\"",
          "\"symbology\": \"ean8\"");
      return target;
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  private static void replace(Path file, String from, String to) throws IOException {
    String text = Files.readString(file);
    assertThat(text).as(file.toString()).contains(from);
    Files.writeString(file, text.replace(from, to));
  }

  @AfterAll
  static void stopPrinter() throws IOException {
    LABEL.close();
  }

  @Autowired MockMvcTester mvc;
  @Autowired PdfRenderer renderer;

  @BeforeEach
  void forgetReceived() {
    assumeTrue(renderer.unavailableReason().isEmpty(), "書体がそろっていないので省略");
    LABEL.clear();
  }

  private void assertNothingReceived() throws InterruptedException {
    assertThat(LABEL.next(NOTHING_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)).as("模擬のプリンタが受け取った文書").isNull();
  }

  private static void assertUnrenderable(MvcTestResult result) {
    assertThat(result).hasStatus(422).bodyJson().extractingPath("$.title").isEqualTo("描けない部品があるので印刷しません");
    assertThat(result).bodyJson().extractingPath("$.issues").asArray().isNotEmpty();
  }

  @Test
  void 帳票の見本に描けない部品があれば_422_で問題を返し_プリンタへ送らない() throws InterruptedException {
    // 画面で開く PDF は作れる（印字データの検証は通り、描くときにだけ分かる誤り）。
    assertThat(mvc.get().uri("/api/samples/pdf?form=binLabels&dataset=undrawable")).hasStatusOk();

    assertUnrenderable(mvc.post().uri("/api/samples/print?form=binLabels&dataset=undrawable&printer=label").exchange());
    assertNothingReceived();
  }

  @Test
  void 帳票の見本にどの書体にもない文字があれば_422_で問題を返し_プリンタへ送らない() throws InterruptedException {
    // 印字データの検証では警告なので、画面で開く PDF は作れる。
    assertThat(mvc.get().uri("/api/samples/pdf?form=binLabels&dataset=missing-glyph")).hasStatusOk();

    MvcTestResult result =
        mvc.post().uri("/api/samples/print?form=binLabels&dataset=missing-glyph&printer=label").exchange();
    assertUnrenderable(result);
    assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("render.missing_glyph");
    assertNothingReceived();
  }

  @Test
  void 工程の_QR_を読んだ作業指示書に描けない部品があれば_422_で問題を返し_プリンタへ送らない()
      throws InterruptedException {
    String code = "code=OP:MO-2612-0418:80";
    assertThat(mvc.get().uri("/api/mes/scan.pdf?" + code)).hasStatusOk();

    assertUnrenderable(mvc.post().uri("/api/mes/scan/print?" + code + "&printer=label").exchange());
    assertNothingReceived();
  }
}
