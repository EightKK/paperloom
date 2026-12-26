package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.text.FontLibrary;
import dev.paperloom.pdf.validation.Issue;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 描くときに見つけた問題（描けなかった部品）を、ブラウザの診断と同じ code・path・message の検証結果で知らせる。
 * 既定では代わりの印を描いて PDF を作り、strict では PDF を作らない。書体のフォルダ（PAPERLOOM_FONTS）があるときだけ動かす。
 */
class RenderDiagnosticsTest {

  /** 10mm の枠に、モジュール 1mm の QR コード（21 モジュール以上なので 21mm 以上要る）を置いた 50×30mm のラベル。 */
  static final String QR_LABEL =
      """
      {"formatVersion":1,"id":"qrLabel","version":1,"title":"QR",
       "paper":{"widthMm":50,"heightMm":30,"marginMm":0},"pagination":{"mode":"single"},
       "inputs":{"values":{"lot":{"type":"string","required":true}}},
       "body":{"type":"box","children":[
         {"type":"text","field":"lot","xMm":2,"yMm":2,"widthMm":30,"heightMm":6},
         {"type":"barcode","symbology":"qrcode","field":"lot","moduleMm":1,"xMm":35,"yMm":2,"widthMm":10,"heightMm":10}]}}
      """;

  /** Code 128（ASCII の文字だけ）のラベル。 */
  static final String CODE128_LABEL =
      """
      {"formatVersion":1,"id":"code128Label","version":1,"title":"Code 128",
       "paper":{"widthMm":50,"heightMm":30,"marginMm":0},"pagination":{"mode":"single"},
       "inputs":{"values":{"code":{"type":"string","required":true}}},
       "body":{"type":"box","children":[
         {"type":"barcode","symbology":"code128","field":"code","xMm":2,"yMm":2,"widthMm":40,"heightMm":10}]}}
      """;

  private static final String QR_TOO_SMALL = "moduleMm 1 mm では枠に収まりません（必要な幅 21.0mm、枠の幅 10.0mm）";
  private static final String NOT_ASCII = "バーコードにできない値です（Code 128 に使えない文字です（あ）。ASCII の文字だけを使えます）";

  private PaperloomPdf renderer;

  @BeforeEach
  void setUp() {
    Path fonts = TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    // 画像はどれも見つからないことにする。
    renderer = PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assets(src -> null).build();
  }

  @Test
  void 枠に収まらないQRコードを部品の場所と件の番号とページで知らせ_PDFは作る() throws IOException {
    List<RenderIssue> issues = new ArrayList<>();
    byte[] pdf =
        renderer.render(
            definition(QR_LABEL), records("lot", "LOT-123"), RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(
        List.of(new RenderIssue(Issue.error("render.barcode_invalid", "/body/children/1", QR_TOO_SMALL), 0, 0, 1)),
        issues);
    assertEquals(1, pageCount(pdf));
  }

  @Test
  void 部品にidがあれば_描く問題にも添える() {
    String definition = QR_LABEL.replace("{\"type\":\"barcode\"", "{\"id\":\"lotQr\",\"type\":\"barcode\"");
    List<RenderIssue> issues = new ArrayList<>();
    renderer.render(definition(definition), records("lot", "LOT-123"), RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(List.of("lotQr"), issues.stream().map(issue -> issue.issue().componentId()).toList());
    assertTrue(issues.getFirst().toString().contains("/body/children/1（lotQr）"));
  }

  @Test
  void 描けない値のある件だけを知らせる() {
    List<RenderIssue> issues = new ArrayList<>();
    renderer.render(
        definition(CODE128_LABEL), records("code", "A-1", "あ", "C-3"), RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(
        List.of(new RenderIssue(Issue.error("render.barcode_invalid", "/body/children/0", NOT_ASCII), 0, 1, 2)), issues);
  }

  @Test
  void 空の値のバーコードはブラウザと同じ文言で知らせる() {
    String definition = CODE128_LABEL.replace("\"required\":true", "\"required\":false");
    List<RenderIssue> issues = new ArrayList<>();
    renderer.render(definition(definition), records("code", ""), RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(
        List.of(new RenderIssue(Issue.error("render.barcode_invalid", "/body/children/0", "バーコードにする値が空です"), 0, 0, 1)),
        issues);
  }

  @Test
  void 読めない画像と下地は_render_asset_missing() {
    FormDefinition definition =
        definition(
            """
            {"formatVersion":1,"id":"image","version":1,"title":"画像",
             "paper":{"widthMm":50,"heightMm":30,"marginMm":0},"pagination":{"mode":"single"},"inputs":{},
             "background":{"src":"images/base.png"},
             "body":{"type":"box","children":[
               {"type":"box","xMm":0,"yMm":0,"widthMm":50,"heightMm":30,"children":[
                 {"type":"image","src":"images/logo.png","xMm":2,"yMm":2,"widthMm":10,"heightMm":5}]}]}}
            """);
    List<RenderIssue> issues = new ArrayList<>();
    renderer.render(definition, List.of(new FormData(Map.of(), Map.of())),
        RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(
        List.of(
            new RenderIssue(Issue.error("render.asset_missing", "/background", "下地の画像「images/base.png」を読み込めません"), 0, 0, 1),
            new RenderIssue(
                Issue.error("render.asset_missing", "/body/children/0/children/0", "画像「images/logo.png」を読み込めません"), 0, 0, 1)),
        issues);
  }

  @Test
  void 表の列の画像が読めなければ_列の場所で知らせ_値が空の行は知らせない() {
    FormDefinition definition =
        definition(
            """
            {"formatVersion":1,"id":"steps","version":1,"title":"手順",
             "paper":{"widthMm":100,"heightMm":100,"marginMm":5},"pagination":{"mode":"flow"},
             "inputs":{"lists":{"lines":{"fields":{"name":{"type":"string"},"figure":{"type":"string"}}}}},
             "body":{"type":"stack","children":[
               {"type":"table","source":"lines","columns":[
                 {"header":"手順","field":"name","weight":1},
                 {"header":"図","field":"figure","weight":1,"image":{"heightMm":60}}]}]}}
            """);
    FormData record =
        FormData.from(
            Json.parseObject(
                "{\"lists\":{\"lines\":[{\"name\":\"1\"},{\"name\":\"2\",\"figure\":\"\"},"
                    + "{\"name\":\"3\",\"figure\":\"figures/a.png\"}]}}"));
    List<RenderIssue> issues = new ArrayList<>();
    renderer.render(definition, List.of(record), RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(
        List.of(
            new RenderIssue(
                Issue.error("render.asset_missing", "/body/children/0/columns/1", "画像「figures/a.png」を読み込めません"), 0, 0, 1)),
        issues);
  }

  @Test
  void flow_の帳票の_row_の子と表の列のバーコードの場所は_vue_の_data_pl_path_と同じ() {
    // 表示しない子（when）があっても、場所は children の中の位置で数える。
    FormDefinition definition =
        definition(
            """
            {"formatVersion":1,"id":"flow","version":1,"title":"flow",
             "paper":{"widthMm":100,"heightMm":100,"marginMm":5},"pagination":{"mode":"flow"},
             "inputs":{"values":{"code":{"type":"string"},"note":{"type":"string"}},
                       "lists":{"lines":{"fields":{"code":{"type":"string"}}}}},
             "body":{"type":"stack","children":[
               {"type":"text","field":"note","when":{"field":"note","isEmpty":false}},
               {"type":"row","children":[
                 {"type":"text","field":"note","widthMm":20,"when":{"field":"note","isEmpty":false}},
                 {"type":"barcode","symbology":"code128","field":"code","widthMm":40,"heightMm":10}]},
               {"type":"table","source":"lines","columns":[
                 {"header":"コード","field":"code","weight":1},
                 {"header":"バーコード","field":"code","weight":2,"barcode":{"symbology":"code128"}}]}]}}
            """);
    FormData record =
        FormData.from(
            Json.parseObject("{\"values\":{\"code\":\"あ\"},\"lists\":{\"lines\":[{\"code\":\"A-1\"},{\"code\":\"あ\"}]}}"));
    List<RenderIssue> issues = new ArrayList<>();
    renderer.render(definition, List.of(record), RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(
        List.of(
            new RenderIssue(Issue.error("render.barcode_invalid", "/body/children/1/children/1", NOT_ASCII), 0, 0, 1),
            new RenderIssue(Issue.error("render.barcode_invalid", "/body/children/2/columns/1", NOT_ASCII), 0, 0, 1)),
        issues);
  }

  @Test
  void 同じ件の同じ部品は_ページや部が変わっても1件にまとめる() {
    // 2部の複写式で、固定行数の表が2ページになる。見出しのバーコードは4ページすべてに描く。
    FormDefinition definition =
        definition(
            """
            {"formatVersion":1,"id":"fixed","version":1,"title":"固定行",
             "paper":{"widthMm":100,"heightMm":60,"marginMm":0},"pagination":{"mode":"fixedRows","list":"lines","rowsPerPage":2},
             "copies":[{"id":"a","label":"控"},{"id":"b","label":"本紙"}],
             "inputs":{"values":{"code":{"type":"string"}},"lists":{"lines":{"fields":{"code":{"type":"string"}}}}},
             "body":{"type":"box","children":[
               {"type":"barcode","symbology":"code128","field":"code","xMm":0,"yMm":0,"widthMm":40,"heightMm":10},
               {"type":"fixedTable","source":"lines","xMm":0,"yMm":15,"rowHeightMm":10,"columns":[
                 {"header":"コード","field":"code","widthMm":30},
                 {"header":"バーコード","field":"code","widthMm":60,"barcode":{"symbology":"code128"}}]}]}}
            """);
    FormData record =
        FormData.from(
            Json.parseObject(
                "{\"values\":{\"code\":\"あ\"},\"lists\":{\"lines\":[{\"code\":\"A-1\"},{\"code\":\"B-2\"},{\"code\":\"あ\"}]}}"));
    List<RenderIssue> issues = new ArrayList<>();
    renderer.render(definition, List.of(record), RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(
        List.of(
            new RenderIssue(Issue.error("render.barcode_invalid", "/body/children/0", NOT_ASCII), 0, 0, 1),
            new RenderIssue(Issue.error("render.barcode_invalid", "/body/children/1/columns/1", NOT_ASCII), 0, 0, 2)),
        issues);
  }

  @Test
  void renderAll_では帳票の番号を持ち_ページはまとめたPDFで数える() {
    List<RenderIssue> issues = new ArrayList<>();
    renderer.renderAll(
        List.of(
            FormJob.of(definition(CODE128_LABEL), records("code", "A-1", "B-2")),
            FormJob.of(definition(QR_LABEL), records("lot", "LOT-123"))),
        RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(
        List.of(new RenderIssue(Issue.error("render.barcode_invalid", "/body/children/1", QR_TOO_SMALL), 1, 0, 3)), issues);
  }

  @Test
  void renderEach_では件の番号を渡した一覧全体で数え_ページは分けたPDFごとに数える() {
    List<RenderIssue> issues = new ArrayList<>();
    renderer.renderEach(
        definition(CODE128_LABEL), records("code", "A-1", "B-2", "あ"), RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(
        List.of(new RenderIssue(Issue.error("render.barcode_invalid", "/body/children/0", NOT_ASCII), 0, 2, 1)), issues);
  }

  @Test
  void strict_では描けない部品があれば出力先に何も書かずに_RenderException() {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    RenderOptions strict = RenderOptions.builder().strict(true).build();
    RenderException error =
        assertThrows(
            RenderException.class, () -> renderer.render(definition(QR_LABEL), records("lot", "LOT-123"), strict, output));
    assertEquals(0, output.size());
    assertEquals(
        List.of(new RenderIssue(Issue.error("render.barcode_invalid", "/body/children/1", QR_TOO_SMALL), 0, 0, 1)),
        error.issues());
    assertTrue(error.getMessage().contains("render.barcode_invalid"), error.getMessage());
  }

  @Test
  void renderEach_はつなぐ_PDF_が読めなければどの出力先も開かない() {
    List<Integer> opened = new ArrayList<>();
    RenderOptions options = RenderOptions.builder().appendPdf("約款", new byte[] {1, 2, 3}).build();
    IllegalArgumentException error =
        assertThrows(
            IllegalArgumentException.class,
            () ->
                renderer.renderEach(
                    definition(CODE128_LABEL),
                    records("code", "A-1", "B-2"),
                    1,
                    options,
                    (index, chunk) -> {
                      opened.add(index);
                      return new ByteArrayOutputStream();
                    }));
    assertTrue(error.getMessage().contains("約款"), error.getMessage());
    assertEquals(List.of(), opened);
  }

  @Test
  void strict_の_renderEach_はどれかの件が描けなければどの出力先も開かない() {
    List<Integer> opened = new ArrayList<>();
    RenderOptions strict = RenderOptions.builder().strict(true).build();
    RenderException error =
        assertThrows(
            RenderException.class,
            () ->
                renderer.renderEach(
                    definition(CODE128_LABEL),
                    records("code", "A-1", "B-2", "あ"),
                    1,
                    strict,
                    (index, chunk) -> {
                      opened.add(index);
                      return new ByteArrayOutputStream();
                    }));
    assertEquals(List.of(), opened);
    assertEquals(List.of(2), error.issues().stream().map(RenderIssue::recordIndex).toList());
  }

  @Test
  void strict_でも描けない部品がなければ_PDF_を作る() throws IOException {
    List<RenderIssue> issues = new ArrayList<>();
    byte[] pdf =
        renderer.render(
            definition(CODE128_LABEL),
            records("code", "A-1", "B-2"),
            RenderOptions.builder().strict(true).onRenderIssue(issues::add).build());
    assertEquals(List.of(), issues);
    assertEquals(2, pageCount(pdf));
  }

  static FormDefinition definition(String json) {
    return new FormDefinition(Json.parseObject(json));
  }

  /** values の1つの項目だけを持つ印字データ。 */
  static List<FormData> records(String field, String... values) {
    List<FormData> records = new ArrayList<>();
    for (String value : values) {
      records.add(new FormData(Map.of(field, value), Map.of()));
    }
    return records;
  }

  private static int pageCount(byte[] pdf) throws IOException {
    try (PDDocument document = Loader.loadPDF(pdf)) {
      return document.getNumberOfPages();
    }
  }
}
