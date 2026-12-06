package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.text.FontLibrary;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** PaperloomPdf の描く手順（しおりの計算、描ける領域のない用紙）。 */
class PaperloomPdfTest {

  @Test
  void しおりは件ごとに最初に描いたページを指す() {
    FormJob job = FormJob.of(new FormDefinition(Json.parseObject("{\"title\":\"ラベル\"}")), records(3));
    DocumentOutline.FormMarks marks =
        PaperloomPdf.formMarks(job, 5, List.of(List.of(1), List.of(1), List.of(2, 3)), RenderOptions.DEFAULT);
    assertEquals(
        List.of(
            new DocumentOutline.RecordMark("1 件目", 5),
            new DocumentOutline.RecordMark("2 件目", 7),
            new DocumentOutline.RecordMark("3 件目", 7)),
        marks.records());
  }

  @Test
  @Timeout(10)
  void しおりの計算は件数とページ数が多くても長くかからない() {
    // 件ごとに全ページを探していたので、件数×ページ数（5万件 × 10万ページ）の手間になっていた。
    int count = 50_000;
    List<List<Integer>> pages = new ArrayList<>();
    for (int number = 1; number <= count; number++) {
      pages.add(List.of(number));
      pages.add(List.of(number));
    }
    FormJob job = FormJob.of(new FormDefinition(Json.parseObject("{\"title\":\"伝票\"}")), records(count));
    DocumentOutline.FormMarks marks = PaperloomPdf.formMarks(job, 0, pages, RenderOptions.DEFAULT);
    assertEquals(count, marks.records().size());
    assertEquals((count - 1) * 2, marks.records().get(count - 1).page());
  }

  @Test
  @Timeout(30)
  void 描ける領域のない_flow_の帳票も検証を止めれば描き終える() throws IOException {
    // 余白が用紙の高さの半分以上（検証では layout.out_of_bounds）。ページの高さが 0 以下になり、
    // 部品を送る先のページを作り続けてメモリを使い果たしていた。
    Path fonts = LibraryCheckTest.TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    FormDefinition definition =
        new FormDefinition(
            Json.parseObject(
                """
                {"formatVersion":1,"id":"t","version":1,"title":"t",
                 "paper":{"widthMm":100,"heightMm":50,"marginMm":30},"pagination":{"mode":"flow"},"inputs":{},
                 "body":{"type":"stack","children":[{"type":"text","text":"A"},{"type":"spacer","heightMm":1}]}}
                """));
    PaperloomPdf renderer = PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).validate(false).build();
    byte[] pdf = renderer.render(definition, records(1));
    try (PDDocument document = Loader.loadPDF(pdf)) {
      assertEquals(true, document.getNumberOfPages() > 1);
    }
  }

  private static List<FormData> records(int count) {
    List<FormData> records = new ArrayList<>();
    for (int index = 0; index < count; index++) {
      records.add(new FormData(Map.of(), Map.of()));
    }
    return records;
  }
}
