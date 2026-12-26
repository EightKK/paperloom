package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.text.FontLibrary;
import dev.paperloom.pdf.trace.RenderTrace;
import dev.paperloom.pdf.trace.TraceEntry;
import dev.paperloom.pdf.trace.TracePageBreak;
import dev.paperloom.pdf.trace.TracePageBreak.Reason;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 表の改ページの指定（group・rowBreaks）で、どの行の前で改ページし、守れなかった指定をどう記録するか。行の高さは
 * 約 5.2mm、内容の領域は 100×50mm なので、列とグループの見出しを除いて1ページに 5〜8 行ほど入る。ブラウザと同じ行で分けることは、
 * test/rendering/print-pages の組（{@link PrintPagesTest} と print-check）で確かめる。
 */
class TablePageBreakTest {

  private static final String GROUP = "\"group\":{\"by\":\"code\",\"header\":{\"field\":\"code\"}%s},";
  private static final String KEEP_SUBTOTAL =
      "\"rowBreaks\":[{\"when\":{\"field\":\"name\",\"equals\":\"小計\"},\"rule\":\"keepWithPrevious\"},"
          + "{\"when\":{\"field\":\"name\",\"equals\":\"改ページ\"},\"rule\":\"pageBreakBefore\"}],";

  private PaperloomPdf renderer;

  @BeforeEach
  void setUp() {
    Path fonts = TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    renderer = PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assets(src -> null).build();
  }

  @Test
  void 小計は_前の行と一緒に次のページへ送る() throws IOException {
    int perPage = trace("", rows("A", 30)).pageBreaks().getFirst().rowIndex();
    List<Map<String, Object>> lines = rows("A", perPage);
    lines.add(row("A", "小計"));
    RenderTrace trace = trace(KEEP_SUBTOTAL, lines);
    assertEquals(List.of(pageBreak(2, Reason.NO_SPACE, perPage - 1, List.of())), trace.pageBreaks());
    assertCells(trace, lines.size());
  }

  @Test
  void ページに入るグループは分けず_入らないグループだけを見出しを繰り返して分ける() throws IOException {
    List<Map<String, Object>> lines = rows("A", 5);
    lines.addAll(rows("B", 5));
    lines.addAll(rows("C", 8));
    RenderTrace trace = trace(GROUP.formatted(",\"keepTogether\":true"), lines);
    List<TracePageBreak> breaks = trace.pageBreaks();
    assertEquals(3, breaks.size());
    assertEquals(pageBreak(2, Reason.NO_SPACE, 5, List.of()), breaks.get(0));
    assertEquals(pageBreak(3, Reason.NO_SPACE, 10, List.of()), breaks.get(1));
    assertEquals(pageBreak(4, Reason.NO_SPACE, breaks.get(2).rowIndex(), List.of("keepTogether")), breaks.get(2));
    assertCells(trace, lines.size());
    List<List<Object>> headers =
        trace.entries().stream()
            .filter(entry -> entry.type().equals("groupHeader"))
            .map(entry -> List.<Object>of(entry.position().page(), entry.rowIndex(), entry.continued()))
            .toList();
    assertEquals(
        List.of(List.of(1, 0, false), List.of(2, 5, false), List.of(3, 10, false), List.of(4, 10, true)), headers);
  }

  @Test
  void 必ず改ページする行で割れた指定を_守れなかった指定として記録する() throws IOException {
    List<Map<String, Object>> lines = rows("A", 2);
    lines.add(row("A", "改ページ"));
    RenderTrace trace = trace(GROUP.formatted(",\"keepTogether\":true") + KEEP_SUBTOTAL, lines);
    assertEquals(List.of(pageBreak(2, Reason.FORCED, 2, List.of("keepTogether"))), trace.pageBreaks());
    assertTrue(trace.toJson().contains("\"relaxedRules\":[\"keepTogether\"]"), trace.toJson());
  }

  @Test
  void 全部の行を離さない指定を守れなければ_入るところまで置いて分け_明細を欠かさない() throws IOException {
    List<Map<String, Object>> lines = new ArrayList<>();
    for (int index = 0; index < 40; index++) {
      lines.add(row("A", "小計"));
    }
    RenderTrace trace = trace(KEEP_SUBTOTAL, lines);
    assertCells(trace, 40);
    assertTrue(trace.pageBreaks().size() >= 4 && trace.pageBreaks().size() <= 6, trace.pageBreaks().toString());
    assertTrue(trace.pageBreaks().stream().allMatch(item -> item.relaxedRules().equals(List.of("keepWithPrevious"))));
  }

  @Test
  void 一ページに収まらない行は_改ページの指定がある表だけエラーにする() throws IOException {
    List<Map<String, Object>> lines = rows("A", 1);
    lines.add(row("A", "長い品名の説明。".repeat(200)));
    assertCellRows(trace("", lines), 2);
    for (String options : List.of(GROUP.formatted(""), KEEP_SUBTOTAL)) {
      List<RenderIssue> found = new ArrayList<>();
      RenderOptions report = RenderOptions.builder().onRenderIssue(found::add).build();
      renderer.renderAll(List.of(job(options, lines)), report, new ByteArrayOutputStream());
      assertEquals(List.of("render.row_too_tall /body/children/0"), found.stream().map(TablePageBreakTest::summary).toList());
      assertTrue(found.getFirst().issue().message().startsWith("一覧の 2 行目が"), found.toString());
      RenderOptions strict = RenderOptions.builder().strict(true).build();
      assertThrows(
          RenderException.class,
          () -> renderer.renderAll(List.of(job(options, lines)), strict, new ByteArrayOutputStream()));
    }
  }

  private RenderTrace trace(String tableOptions, List<Map<String, Object>> lines) throws IOException {
    List<RenderTrace> traces = new ArrayList<>();
    RenderOptions options = RenderOptions.builder().onRenderTrace(traces::add).build();
    renderer.renderAll(List.of(job(tableOptions, lines)), options, new ByteArrayOutputStream());
    return traces.getFirst();
  }

  private static FormJob job(String tableOptions, List<Map<String, Object>> lines) {
    String definition =
        """
        {"formatVersion":1,"id":"breaks","version":1,"title":"改ページ",
         "paper":{"widthMm":120,"heightMm":70,"marginMm":10},"pagination":{"mode":"flow"},
         "inputs":{"lists":{"lines":{"fields":{"code":{"type":"string"},"name":{"type":"string"}}}}},
         "body":{"type":"stack","children":[
           {"type":"table","source":"lines",%s"columns":[{"header":"品名","field":"name","weight":1}]}]}}
        """
            .formatted(tableOptions);
    return FormJob.of(new FormDefinition(Json.parseObject(definition)), List.of(new FormData(Map.of(), Map.of("lines", lines))));
  }

  private static List<Map<String, Object>> rows(String code, int count) {
    return new ArrayList<>(IntStream.range(0, count).mapToObj(index -> row(code, "品" + (index + 1))).toList());
  }

  private static Map<String, Object> row(String code, String name) {
    return Map.of("code", code, "name", name);
  }

  private static TracePageBreak pageBreak(int page, Reason reason, int rowIndex, List<String> relaxedRules) {
    return new TracePageBreak(page, 0, null, reason, "/body/children/0", rowIndex, relaxedRules);
  }

  private static String summary(RenderIssue issue) {
    return issue.issue().code() + " " + issue.issue().path();
  }

  /** すべての行を、1回ずつ順に描いている。 */
  private static void assertCells(RenderTrace trace, int rows) {
    assertCellRows(trace, rows);
    assertEquals(rows, trace.entries().stream().filter(entry -> entry.type().equals("cell")).count());
  }

  private static void assertCellRows(RenderTrace trace, int rows) {
    List<Integer> drawn =
        trace.entries().stream().filter(entry -> entry.type().equals("cell")).map(TraceEntry::rowIndex).distinct().toList();
    assertEquals(IntStream.range(0, rows).boxed().toList(), drawn);
  }
}
