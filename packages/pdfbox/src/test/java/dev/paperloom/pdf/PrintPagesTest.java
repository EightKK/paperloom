package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.FontLibrary;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * ブラウザの print-check と同じ帳票定義と印字データ（リポジトリ最上位の test/rendering/print-pages）を Java で描き、ページ数と、
 * ページごとの印（ROW001〜ROW120）の数が Chrome で印刷したときと同じになることを確かめる。
 * 印はすべて1回だけ、ページの描ける領域の中に描く（描ける領域の外に描いて切れた印は、数えずに失敗にする）。
 */
class PrintPagesTest {

  /** 印字データに書いた印の数（ROW001〜ROW120）。 */
  private static final int MARKER_COUNT = 120;

  static Stream<Arguments> cases() {
    JsonObject cases = JsonObject.of(Json.read(directory().resolve("cases.json")));
    return cases.objects("cases").stream().map(testCase -> Arguments.of(testCase.string("name"), testCase));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("cases")
  void 印をすべて1回だけ描ける領域に描きChromeと同じページに分ける(String name, JsonObject testCase) throws IOException {
    Path fonts = TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    FormDefinition definition = DefinitionLoader.load(directory().resolve(testCase.string("definition")));
    List<FormData> records = FormData.listFromFile(directory().resolve(testCase.string("data")));
    PaperloomPdf renderer =
        PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assetDirectory(directory()).build();
    byte[] pdf = renderer.render(definition, records);
    try (PDDocument document = Loader.loadPDF(pdf)) {
      List<PageMarkers.Marker> markers = PageMarkers.read(document);
      double marginMm = definition.paper().marginMm();
      List<String> outside = new ArrayList<>();
      for (PageMarkers.Marker marker : markers) {
        if (!marker.isInside(document.getPage(marker.page() - 1), marginMm)) {
          outside.add(marker.text() + "（" + marker.page() + " ページ）");
        }
      }
      assertEquals(List.of(), outside, "描ける領域の外の印");
      assertEquals(expectedMarkers(), markers.stream().map(PageMarkers.Marker::text).sorted().toList(), "印はすべて1回だけ描く");
      assertEquals(testCase.integer("pages", 0), document.getNumberOfPages(), "ページ数");
      assertEquals(testCase.list("markersPerPage").stream().map(count -> ((Number) count).intValue()).toList(), countsPerPage(markers, document.getNumberOfPages()), "ページごとの印の数");
    }
  }

  private static List<String> expectedMarkers() {
    return IntStream.rangeClosed(1, MARKER_COUNT).mapToObj(number -> String.format("ROW%03d", number)).toList();
  }

  private static List<Integer> countsPerPage(List<PageMarkers.Marker> markers, int pages) {
    return IntStream.rangeClosed(1, pages)
        .mapToObj(page -> (int) markers.stream().filter(marker -> marker.page() == page).count())
        .toList();
  }

  private static Path directory() {
    return TestPaths.root().resolve("test/rendering/print-pages");
  }
}
