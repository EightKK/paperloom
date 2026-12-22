package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.FontLibrary;
import dev.paperloom.pdf.validation.Issue;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 大きさの決まった帳票で、描ける領域（ラベル用紙では1面）からはみ出した部品を render.page_overflow で知らせる。
 * Java は描ける領域で切って描くので、知らせないとはみ出した部分（ロット番号など）が印刷物から黙って欠ける。
 * ブラウザの診断と同じ帳票定義・印字データ・期待値（リポジトリ最上位の test/rendering/page-overflow）を読む。
 * 書体のフォルダ（PAPERLOOM_FONTS）があるときだけ動かす。
 */
class PageOverflowTest {

  /**
   * 外部のレビューの再現。高さ 60mm の用紙の y = 50mm に heightMm 10 の stack を置き、heightMm 6 の文字を3つ並べる。
   * 検証は layout.out_of_bounds（stack の場所）で止めるので、検証を止めて描いたときの振る舞いを確かめる。
   */
  private static final String STACK_OF_LOTS =
      """
      {"formatVersion":1,"id":"stackOfLots","version":1,"title":"ロット",
       "paper":{"widthMm":100,"heightMm":60,"marginMm":0},"pagination":{"mode":"single"},
       "inputs":{"values":{"lot":{"type":"string","required":true}}},
       "body":{"type":"box","children":[
         {"type":"stack","xMm":0,"yMm":50,"widthMm":80,"heightMm":10,"gapMm":0.5,"children":[
           {"type":"text","text":"LOT_076","heightMm":6},
           {"type":"text","text":"LOT_077","heightMm":6},
           {"type":"text","field":"lot","heightMm":6}]}]}}
      """;

  private FontLibrary fonts;

  @BeforeEach
  void setUp() {
    Path directory = TestPaths.fonts();
    assumeTrue(directory != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    fonts = FontLibrary.fromDirectory(directory);
  }

  static Stream<Arguments> cases() {
    JsonObject cases = JsonObject.of(Json.read(directory().resolve("cases.json")));
    return cases.objects("cases").stream().map(testCase -> Arguments.of(testCase.string("name"), testCase));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("cases")
  void ブラウザと同じ部品を同じ文で知らせ_用紙1枚を1ページに描く(String name, JsonObject testCase) throws IOException {
    FormDefinition definition = DefinitionLoader.load(directory().resolve(testCase.string("definition")));
    List<FormData> records = FormData.listFromFile(directory().resolve(testCase.string("data")));
    List<RenderIssue> issues = new ArrayList<>();
    byte[] pdf = renderer().render(definition, records, RenderOptions.builder().onRenderIssue(issues::add).build());
    // ブラウザは同じ部品の問題を1件にまとめ、Java は件ごとに知らせるので、件の違いを除いて比べる。
    List<String> expected = testCase.objects("issues").stream().map(PageOverflowTest::summary).toList();
    List<String> actual = issues.stream().map(issue -> summary(issue.issue())).distinct().toList();
    assertEquals(expected, actual);
    assertEquals(testCase.integer("pages", 0), pageCount(pdf));
  }

  @Test
  void はみ出した件ごとに_件の番号とページを付けて知らせる() {
    FormDefinition definition = DefinitionLoader.load(directory().resolve("lot-label.json"));
    List<FormData> records = FormData.listFromFile(directory().resolve("lot-label-data.json"));
    List<RenderIssue> issues = new ArrayList<>();
    renderer().render(definition, records, RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(
        List.of("0 1 /body/children/0/children/2", "1 2 /body/children/0/children/2"),
        issues.stream().map(issue -> issue.recordIndex() + " " + issue.pageNumber() + " " + issue.issue().path()).toList());
  }

  @Test
  void strict_でははみ出した部品があれば出力先に何も書かずに_RenderException() {
    FormDefinition definition = DefinitionLoader.load(directory().resolve("lot-label.json"));
    List<FormData> records = FormData.listFromFile(directory().resolve("lot-label-data.json"));
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    RenderOptions strict = RenderOptions.builder().strict(true).build();
    RenderException error = assertThrows(RenderException.class, () -> renderer().render(definition, records, strict, output));
    assertEquals(0, output.size());
    assertEquals(
        List.of("render.page_overflow", "render.page_overflow"),
        error.issues().stream().map(issue -> issue.issue().code()).toList());
  }

  @Test
  void 補正で本体の枠線や塗りが欠けるときは補正を案内する() {
    for (String key : List.of("stroke", "fill")) {
      FormDefinition definition = new FormDefinition(Json.parseObject("""
          {"formatVersion":1,"id":"painted","version":1,"title":"補正",
           "paper":{"widthMm":100,"heightMm":60,"marginMm":0},"pagination":{"mode":"single"},
           "inputs":{"values":{"lot":{"type":"string"}}},
           "body":{"type":"box","%s":"#000000","children":[
             {"type":"text","field":"lot","xMm":5,"yMm":5,"widthMm":20,"heightMm":5}]}}
          """.formatted(key)));
      List<FormData> records = FormData.listFromJson("{\"values\":{\"lot\":\"A\"}}");
      RenderOptions options = RenderOptions.builder().strict(true).printOffsetMm(-1, 0).build();
      RenderException error = assertThrows(RenderException.class, () -> renderer().render(definition, records, options));
      assertEquals("/body", error.issues().getFirst().issue().path());
      assertEquals("印字位置補正により用紙の左に約 1mm はみ出しています。補正値を確認してください",
          error.issues().getFirst().issue().message());
    }
  }

  @Test
  void 補正で用紙から欠ける部品はstrictで止める() throws IOException {
    FormDefinition definition = DefinitionLoader.load(directory().resolve("lot-label-inside.json"));
    List<FormData> records = FormData.listFromFile(directory().resolve("lot-label-data.json"));
    RenderOptions options = RenderOptions.builder().strict(true).printOffsetMm(0, 6).build();
    RenderException error = assertThrows(RenderException.class, () -> renderer().render(definition, records, options));
    assertEquals("render.page_overflow", error.issues().getFirst().issue().code());
  }

  @Test
  void strict_でも用紙の中に収まれば_PDF_を作る() throws IOException {
    FormDefinition definition = DefinitionLoader.load(directory().resolve("lot-label-inside.json"));
    List<FormData> records = FormData.listFromFile(directory().resolve("lot-label-data.json"));
    byte[] pdf = renderer().render(definition, records, RenderOptions.builder().strict(true).build());
    assertEquals(2, pageCount(pdf));
  }

  @Test
  void 検証で止める_stack_のはみ出しも_検証を止めて描けば落ちずに用紙からはみ出した子を知らせる() throws IOException {
    FormDefinition definition = new FormDefinition(Json.parseObject(STACK_OF_LOTS));
    List<FormData> records = List.of(FormData.from(Json.parseObject("{\"values\":{\"lot\":\"FINAL_LOT_078\"}}")));
    assertEquals(
        List.of("layout.out_of_bounds /body/children/0"),
        renderer().validate(definition, records).stream().map(issue -> issue.code() + " " + issue.path()).toList());
    List<RenderIssue> issues = new ArrayList<>();
    PaperloomPdf unchecked = PaperloomPdf.builder().fonts(fonts).validate(false).build();
    byte[] pdf =
        assertDoesNotThrow(
            () -> unchecked.render(definition, records, RenderOptions.builder().onRenderIssue(issues::add).build()));
    assertEquals(
        List.of(
            Issue.error(
                "render.page_overflow",
                "/body/children/0/children/1",
                "用紙の描ける領域から、下に約 2.5mm はみ出しています。はみ出した部分は印刷されません"),
            Issue.error(
                "render.page_overflow",
                "/body/children/0/children/2",
                "用紙の描ける領域から、下に約 9mm はみ出しています。はみ出した部分は印刷されません")),
        issues.stream().map(RenderIssue::issue).toList());
    assertEquals(1, pageCount(pdf));
  }

  private PaperloomPdf renderer() {
    return PaperloomPdf.builder().fonts(fonts).build();
  }

  private static String summary(JsonObject issue) {
    return issue.string("severity") + " " + issue.string("code") + " " + issue.string("path") + " " + issue.string("message");
  }

  private static String summary(Issue issue) {
    return (issue.isError() ? "error" : "warning") + " " + issue.code() + " " + issue.path() + " " + issue.message();
  }

  private static int pageCount(byte[] pdf) throws IOException {
    try (PDDocument document = Loader.loadPDF(pdf)) {
      return document.getNumberOfPages();
    }
  }

  private static Path directory() {
    return TestPaths.root().resolve("test/rendering/page-overflow");
  }
}
