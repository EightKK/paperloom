package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** しおりの計算（印字データ1件ごとに、その件を最初に描いたページ）。 */
class DocumentOutlineTest {

  @Test
  void しおりは件ごとに最初に描いたページを指す() {
    FormJob job = FormJob.of(new FormDefinition(Json.parseObject("{\"title\":\"ラベル\"}")), records(3));
    DocumentOutline.FormMarks marks =
        DocumentOutline.formMarks(job, 5, List.of(List.of(1), List.of(1), List.of(2, 3)), RenderOptions.DEFAULT);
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
    DocumentOutline.FormMarks marks = DocumentOutline.formMarks(job, 0, pages, RenderOptions.DEFAULT);
    assertEquals(count, marks.records().size());
    assertEquals((count - 1) * 2, marks.records().get(count - 1).page());
  }

  private static List<FormData> records(int count) {
    List<FormData> records = new ArrayList<>();
    for (int index = 0; index < count; index++) {
      records.add(new FormData(Map.of(), Map.of()));
    }
    return records;
  }
}
