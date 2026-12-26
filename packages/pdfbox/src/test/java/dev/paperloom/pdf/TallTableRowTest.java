package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.text.FontLibrary;
import dev.paperloom.pdf.trace.RenderTrace;
import dev.paperloom.pdf.trace.TraceEntry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * flow の帳票の、1ページより高い表の行（2段の明細では1件）の改ページ。行の続きを次のページへ、文字の行の境で分けて描く。
 * 期待値は、同じ帳票定義と印字データを Chrome で印刷して数えた、ページごとの印（ROW001 など）の数。
 * 用紙はどれも 100mm × 60mm・余白 4mm、表の文字は 9pt（1ページに文字の行が 11 行ほど入る）。
 */
class TallTableRowTest {

  private static final String ONE_COLUMN = "[{\"header\":\"備考\",\"field\":\"remarks\",\"weight\":1}]";
  private static final String TWO_TIER =
      "[{\"header\":\"No.\",\"field\":\"no\",\"weight\":1},"
          + "{\"header\":\"品名\",\"field\":\"name\",\"weight\":3,\"lower\":{\"header\":\"備考\",\"field\":\"remarks\"}}]";

  private static final String SVG =
      "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\"><rect width=\"10\" height=\"10\"/></svg>";

  private PaperloomPdf renderer;

  @BeforeEach
  void setUp() {
    Path fonts = TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    renderer = PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).build();
  }

  @Test
  void 続きの最後のページに1行だけ残さず2行を送る() throws IOException {
    // CSS の widows（既定 2）。12 行なら 1 ページ目に 11 行入るが、10 行と 2 行に分ける。
    assertEquals(Map.of("ROW", List.of(10, 2)), render("", ONE_COLUMN, List.of(Map.of("remarks", lines("ROW", 12)))));
    assertEquals(Map.of("ROW", List.of(11, 10, 2)), render("", ONE_COLUMN, List.of(Map.of("remarks", lines("ROW", 23)))));
  }

  @Test
  void 最後の行はセルの下の余白と罫線と同じページに置く() throws IOException {
    // 余白 3mm では 11 行すべてがページに入っても、下の余白が入らないので最後の行を送り、widows で 9 行と 2 行にする。
    assertEquals(
        Map.of("ROW", List.of(9, 2)),
        render("\"cellPaddingMm\":3,", ONE_COLUMN, List.of(Map.of("remarks", lines("ROW", 11)))));
  }

  @Test
  void 高い行はページの途中から始めず_前後の行とは行の間で改ページする() throws IOException {
    List<Map<String, Object>> rows = new ArrayList<>();
    rows.add(Map.of("remarks", "PRE001"));
    rows.add(Map.of("remarks", "PRE002"));
    rows.add(Map.of("remarks", lines("ROW", 30)));
    rows.add(Map.of("remarks", "POST001"));
    assertEquals(
        Map.of("PRE", List.of(2, 0, 0, 0), "ROW", List.of(0, 11, 11, 8), "POST", List.of(0, 0, 0, 1)),
        render("", ONE_COLUMN, rows));
  }

  @Test
  void 列ごとに文字の行の境で分け_短い列は最初のページに描く() throws IOException {
    String columns =
        "[{\"header\":\"短い\",\"field\":\"short\",\"weight\":1,\"backgroundColor\":\"#FFDDDD\"},"
            + "{\"header\":\"長い\",\"field\":\"remarks\",\"weight\":2}]";
    List<Map<String, Object>> rows =
        List.of(
            Map.of("short", "SA001", "remarks", "RA001"),
            Map.of("short", lines("SB", 2), "remarks", lines("ROW", 30)),
            Map.of("short", "SC001", "remarks", "RC001"));
    assertEquals(
        Map.of(
            "SA", List.of(1, 0, 0, 0), "RA", List.of(1, 0, 0, 0), "SB", List.of(0, 2, 0, 0),
            "ROW", List.of(0, 11, 11, 8), "SC", List.of(0, 0, 0, 1), "RC", List.of(0, 0, 0, 1)),
        render("", columns, rows));
  }

  @Test
  void 二段の明細の上段が高ければ上段を分けて下段は続きの後に描く() throws IOException {
    assertEquals(
        Map.of("UP", List.of(9, 10, 9, 2), "LOW", List.of(0, 0, 0, 1), "NO", List.of(1, 0, 0, 0)),
        render("", TWO_TIER, List.of(Map.of("no", "NO001", "name", lines("UP", 30), "remarks", "LOW001"))));
  }

  @Test
  void 二段の明細の上段と下段がどちらも高ければ順に分ける() throws IOException {
    assertEquals(
        Map.of("UP", List.of(9, 6, 0, 0), "ROW", List.of(0, 3, 10, 2), "NO", List.of(1, 0, 0, 0)),
        render("", TWO_TIER, List.of(Map.of("no", "NO001", "name", lines("UP", 15), "remarks", lines("ROW", 15)))));
  }

  @Test
  void 下段の最初の行がページに入るだけあれば1行でも描く() throws IOException {
    assertEquals(
        Map.of("UP", List.of(9, 8, 0), "ROW", List.of(0, 1, 9), "NO", List.of(1, 0, 0)),
        render("", TWO_TIER, List.of(Map.of("no", "NO001", "name", lines("UP", 17), "remarks", lines("ROW", 10)))));
  }

  @Test
  void 下段の最初の行が入らなければ下段の文字を余白ごと次のページへ送る() throws IOException {
    assertEquals(
        Map.of("UP", List.of(9, 9, 0, 0), "ROW", List.of(0, 0, 8, 2), "NO", List.of(1, 0, 0, 0)),
        render("", TWO_TIER, List.of(Map.of("no", "NO001", "name", lines("UP", 18), "remarks", lines("ROW", 10)))));
  }

  @Test
  void 続きのページに描く列のバーコードが描けなければ_列の場所とそのページで知らせる() {
    // 1件目が 1〜3 ページにまたがり、2件目は 3 ページ目（続きのページ）に描く。2件目の値は Code 128 にできない。
    String columns =
        "[{\"header\":\"備考\",\"field\":\"remarks\",\"weight\":2},"
            + "{\"header\":\"コード\",\"field\":\"no\",\"weight\":1,\"barcode\":{\"symbology\":\"code128\"}}]";
    List<Map<String, Object>> rows =
        List.of(Map.of("no", "A-1", "remarks", lines("ROW", 30)), Map.of("no", "あ", "remarks", "NEXT001"));
    List<RenderIssue> issues = new ArrayList<>();
    renderer.render(
        definition("", columns),
        List.of(new FormData(Map.of(), Map.of("items", rows))),
        RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(
        List.of("render.barcode_invalid /body/children/0/columns/1 3"),
        issues.stream()
            .map(issue -> issue.issue().code() + " " + issue.issue().path() + " " + issue.pageNumber())
            .toList());
  }

  @ParameterizedTest(name = "高さ {0}mm の画像は {1} ページ目")
  @CsvSource({"40, 1", "46, 2"})
  void 高い行の列の画像は_途中で分けずに入るページへ1回だけ描く(double heightMm, int page) {
    // 行の文字は 1〜3 ページにまたがる。1ページ目には見出しと上下の余白があり、46mm の画像は続きのページに描く。
    String columns =
        "[{\"header\":\"備考\",\"field\":\"remarks\",\"weight\":2},"
            + "{\"header\":\"図\",\"field\":\"no\",\"weight\":1,\"image\":{\"heightMm\":" + heightMm + "}}]";
    List<Map<String, Object>> rows = List.of(Map.of("no", "a.svg", "remarks", lines("ROW", 30)));
    List<RenderTrace> traces = new ArrayList<>();
    PaperloomPdf.builder()
        .fonts(FontLibrary.fromDirectory(TestPaths.fonts()))
        .assets(src -> SVG.getBytes(StandardCharsets.UTF_8))
        .build()
        .render(
            definition("", columns),
            List.of(new FormData(Map.of(), Map.of("items", rows))),
            RenderOptions.builder().strict(true).onRenderTrace(traces::add).build());
    assertEquals(3, traces.getFirst().pageCount());
    List<TraceEntry> images =
        traces.getFirst().entries().stream().filter(entry -> entry.path().equals("/body/children/0/columns/1")).toList();
    assertEquals(1, images.size());
    assertEquals(page, images.getFirst().position().page());
    assertEquals(heightMm, images.getFirst().boundsMm().height(), 0.05);
  }

  /** 印（英大文字の後に3桁の数字）を1行ずつ並べた文字。 */
  private static String lines(String prefix, int count) {
    return IntStream.rangeClosed(1, count).mapToObj(number -> String.format("%s%03d", prefix, number)).collect(Collectors.joining("\n"));
  }

  /**
   * 1列か2段の明細の表を描き、印の英字ごとに、ページごとの印の数を返す。印はすべて1回だけ、描ける領域の中に描くことも確かめる。
   *
   * @param tableOptions 表の項目（"cellPaddingMm":3, のように、末尾にカンマを付ける）
   */
  private Map<String, List<Integer>> render(String tableOptions, String columns, List<Map<String, Object>> rows)
      throws IOException {
    FormDefinition definition = definition(tableOptions, columns);
    byte[] pdf = renderer.render(definition, List.of(new FormData(Map.of(), Map.of("items", rows))));
    try (PDDocument document = Loader.loadPDF(pdf)) {
      List<PageMarkers.Marker> markers = PageMarkers.read(document);
      List<String> outside =
          markers.stream()
              .filter(marker -> !marker.isInside(document.getPage(marker.page() - 1), definition.paper().marginMm()))
              .map(PageMarkers.Marker::text)
              .toList();
      assertEquals(List.of(), outside, "描ける領域の外の印");
      List<String> texts = markers.stream().map(PageMarkers.Marker::text).toList();
      assertEquals(texts.stream().distinct().toList(), texts, "同じ印を2回描かない");
      return countsByPrefix(markers, document.getNumberOfPages());
    }
  }

  /** 本体の stack に、一覧 items の表を1つだけ置いた帳票定義。 */
  private static FormDefinition definition(String tableOptions, String columns) {
    return new FormDefinition(
        Json.parseObject(
            """
            {"formatVersion":1,"id":"tallRow","version":1,"title":"高い行",
             "paper":{"widthMm":100,"heightMm":60,"marginMm":4},"pagination":{"mode":"flow"},
             "inputs":{"lists":{"items":{"fields":{"no":{"type":"string"},"name":{"type":"string"},
               "short":{"type":"string"},"remarks":{"type":"string"}}}}},
             "body":{"type":"stack","children":[{"type":"table","source":"items",%s"columns":%s}]}}
            """
                .formatted(tableOptions, columns)));
  }

  private static Map<String, List<Integer>> countsByPrefix(List<PageMarkers.Marker> markers, int pages) {
    return markers.stream()
        .map(marker -> marker.text().replaceAll("\\d+$", ""))
        .distinct()
        .collect(
            Collectors.toMap(
                prefix -> prefix,
                prefix ->
                    IntStream.rangeClosed(1, pages)
                        .mapToObj(
                            page ->
                                (int)
                                    markers.stream()
                                        .filter(marker -> marker.page() == page && marker.text().matches(prefix + "\\d+"))
                                        .count())
                        .toList()));
  }
}
