package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * どこに何を描いたかの記録（onRenderTrace）。ブラウザの記録と合うことは compare-renderers で確かめるので、ここでは、
 * ブラウザでは測れない flow の帳票の改ページと、公開している指定の働きを確かめる。書体のフォルダがあるときだけ動かす。
 */
class RenderTraceTest {

  /** 内容の領域が 100×50mm の、表のある flow の帳票。note を長くすると、行がページの境で分かれる。 */
  private static final String FLOW =
      """
      {"formatVersion":1,"id":"flowList","version":3,"title":"一覧",
       "paper":{"widthMm":120,"heightMm":70,"marginMm":10},
       "pagination":{"mode":"flow","pageNumber":{"position":"bottom-right"}},
       "inputs":{"values":{"title":{"type":"string"},"note":{"type":"string"}},
                 "lists":{"lines":{"fields":{"name":{"type":"string"}}}}},
       "body":{"type":"stack","children":[
         {"type":"text","id":"title","field":"title","heightMm":6},
         {"type":"text","id":"note","field":"note","when":{"field":"note","isEmpty":false}},
         {"type":"table","id":"lines","source":"lines","columns":[{"header":"品名","field":"name","weight":1}]}]}}
      """;

  private static final String QR_ERROR = RenderDiagnosticsTest.QR_LABEL;

  private PaperloomPdf renderer;

  @BeforeEach
  void setUp() {
    Path fonts = TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    renderer = PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assets(src -> null).build();
  }

  @Test
  void 指定しなければ値と描いた文字を記録しない() throws IOException {
    RenderTrace trace = traceOf(FLOW, flowData("極秘の題", 1), false);
    assertFalse(trace.includesValues());
    assertTrue(trace.entries().stream().allMatch(entry -> entry.values() == null));
    assertFalse(trace.toJson().contains("極秘の題"), trace.toJson());
    assertEquals("title", entry(trace, "title").sourceField());
  }

  @Test
  void 値を含める指定で_書式の前の値と描いた文字を記録する() throws IOException {
    TraceEntry title = entry(traceOf(FLOW, flowData("一覧", 1), true), "title");
    assertEquals(new TraceEntry.Values("一覧", "一覧"), title.values());
    assertEquals(new TraceEntry.Overflow(0, 0.0), title.overflowMm());
    assertNotNull(title.fontPt());
  }

  @Test
  void 高さを決めないshrinkの文字は_幅に収まらないときだけはみ出しを記録する() throws IOException {
    String definition = FLOW.replace("\"heightMm\":6", "\"fit\":\"shrink\"");
    assertNull(entry(traceOf(definition, flowData("一覧", 1), true), "title").overflowMm());
    TraceEntry.Overflow overflow =
        entry(traceOf(definition, flowData("長い題".repeat(60), 1), true), "title").overflowMm();
    assertTrue(overflow.width() > 0, overflow.toString());
    assertEquals(0.0, overflow.height());
  }

  @Test
  void 表の途中の改ページと_続きのページで繰り返した見出しを記録する() throws IOException {
    RenderTrace trace = traceOf(FLOW, flowData("一覧", 20), true);
    assertTrue(trace.pageCount() > 1);
    assertEquals(trace.pageCount() - 1, trace.pageBreaks().size());
    TracePageBreak first = trace.pageBreaks().getFirst();
    assertEquals(Reason.NO_SPACE, first.reason());
    assertEquals("/body/children/2", first.path());
    List<TraceEntry> cells = trace.entries().stream().filter(entry -> entry.type().equals("cell")).toList();
    assertEquals(IntStream.range(0, 20).boxed().toList(), cells.stream().map(TraceEntry::rowIndex).toList());
    assertEquals(first.page(), cells.get(first.rowIndex()).position().page());
    assertEquals(first.page() - 1, cells.get(first.rowIndex() - 1).position().page());
    List<TraceEntry> headers = trace.entries().stream().filter(entry -> entry.type().equals("headerCell")).toList();
    assertEquals(
        IntStream.range(0, trace.pageCount()).mapToObj(page -> page > 0).toList(),
        headers.stream().map(TraceEntry::continued).toList());
  }

  @Test
  void ページより高い行の続きを_同じ行の続きとして記録する() throws IOException {
    String longName = "長い品名の説明。".repeat(200);
    FormData data = data("{\"values\":{\"title\":\"一覧\"},\"lists\":{\"lines\":[{\"name\":\"" + longName + "\"}]}}");
    RenderTrace trace = traceOf(FLOW, data, true);
    List<TraceEntry> cells = trace.entries().stream().filter(entry -> entry.type().equals("cell")).toList();
    assertTrue(cells.size() > 1);
    assertFalse(cells.getFirst().continued());
    assertTrue(cells.stream().skip(1).allMatch(TraceEntry::continued));
    assertTrue(cells.stream().allMatch(cell -> longName.equals(cell.values().displayText())));
    assertEquals(Reason.TALL_CONTENT, trace.pageBreaks().getLast().reason());
  }

  @Test
  void ページより高いrowの続きは_中の表の行と_その後の部品も続きとして記録する() throws IOException {
    String table = FLOW.substring(FLOW.indexOf("{\"type\":\"table\""), FLOW.indexOf("]}}\n"));
    String nested =
        "{\"type\":\"row\",\"children\":[{\"type\":\"stack\",\"weight\":1,\"children\":["
            + table
            + ",{\"type\":\"text\",\"id\":\"after\",\"text\":\"表の後\"}]}]}";
    RenderTrace trace = traceOf(FLOW.replace(table, nested), flowData("一覧", 20), false);
    List<TraceEntry> parts =
        trace.entries().stream()
            .filter(entry -> entry.type().equals("cell") || "after".equals(entry.componentId()))
            .toList();
    int firstPage = parts.getFirst().position().page();
    assertTrue(parts.getLast().position().page() > firstPage);
    assertEquals(
        parts.stream().map(entry -> entry.position().page() > firstPage).toList(),
        parts.stream().map(TraceEntry::continued).toList());
  }

  @Test
  void 描かなかった部品を理由を付けて記録する() throws IOException {
    RenderTrace trace = traceOf(FLOW, flowData("一覧", 1), false);
    assertEquals(TraceEntry.HiddenReason.CONDITION, entry(trace, "note").hiddenReason());
    RenderTrace broken = traceOf(QR_ERROR, data("{\"values\":{\"lot\":\"LOT-123\"}}"), true);
    TraceEntry barcode = broken.entries().getLast();
    assertEquals(TraceEntry.HiddenReason.RENDER_ERROR, barcode.hiddenReason());
    assertEquals(new TraceEntry.Values("LOT-123", null), barcode.values());
  }

  @Test
  void 表の列の画像は_値と枠と描かなかった理由を記録し_描いた文字は持たない() throws IOException {
    String definition =
        FLOW.replace(
            "\"weight\":1}]",
            "\"weight\":1},{\"header\":\"図\",\"field\":\"figure\",\"weight\":1,\"image\":{\"heightMm\":20}}]")
            .replace("\"name\":{\"type\":\"string\"}", "\"name\":{\"type\":\"string\"},\"figure\":{\"type\":\"string\"}");
    String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\"><rect width=\"10\" height=\"10\"/></svg>";
    renderer =
        PaperloomPdf.builder()
            .fonts(FontLibrary.fromDirectory(TestPaths.fonts()))
            .assets(src -> src.equals("a.svg") ? svg.getBytes(StandardCharsets.UTF_8) : null)
            .build();
    FormData data =
        data("{\"values\":{\"title\":\"手順\"},\"lists\":{\"lines\":[{\"figure\":\"a.svg\"},{\"figure\":\"\"},{\"figure\":\"b.svg\"}]}}");
    List<TraceEntry> cells =
        traceOf(definition, data, true).entries().stream().filter(entry -> entry.path().endsWith("/columns/1")).toList();
    assertEquals(3, cells.size());
    TraceEntry drawn = cells.stream().filter(entry -> entry.rowIndex() == 0).findFirst().orElseThrow();
    assertEquals(new TraceEntry.Values("a.svg", null), drawn.values());
    assertNull(drawn.hiddenReason());
    assertEquals(20, drawn.boundsMm().height(), 0.05);
    assertEquals(
        Map.of(1, TraceEntry.HiddenReason.EMPTY_VALUE, 2, TraceEntry.HiddenReason.RENDER_ERROR),
        cells.stream()
            .filter(entry -> entry.hiddenReason() != null)
            .collect(Collectors.toMap(TraceEntry::rowIndex, TraceEntry::hiddenReason)));
  }

  @Test
  void 帳票ごとに記録を渡し_ページはPDF全体で数える() throws IOException {
    List<RenderTrace> traces = new ArrayList<>();
    FormDefinition definition = definition(FLOW);
    FormJob job = FormJob.of(definition, List.of(flowData("一覧", 1)));
    renderer.renderAll(List.of(job, job), options(traces), new ByteArrayOutputStream());
    assertEquals(List.of(0, 1), traces.stream().map(RenderTrace::jobIndex).toList());
    assertEquals(List.of(1, 1), traces.stream().map(RenderTrace::pageCount).toList());
    assertEquals(2, entry(traces.get(1), "title").position().page());
  }

  @Test
  void 分けたPDFでは_件の番号を渡した一覧の全体で数える() throws IOException {
    List<RenderTrace> traces = new ArrayList<>();
    List<FormData> records = List.of(flowData("1", 1), flowData("2", 1), flowData("3", 1));
    renderer.renderEach(definition(FLOW), records, 2, options(traces), (index, chunk) -> new ByteArrayOutputStream());
    assertEquals(2, traces.size());
    assertEquals(2, entry(traces.get(1), "title").position().recordIndex());
  }

  @Test
  void strictで描けないときは_原因を調べられるよう記録を渡してから失敗を知らせる() {
    List<RenderTrace> traces = new ArrayList<>();
    RenderOptions strict = RenderOptions.builder().strict(true).onRenderTrace(traces::add).build();
    List<FormData> records = List.of(data("{\"values\":{\"lot\":\"LOT-123\"}}"));
    assertThrows(RenderException.class, () -> renderer.render(definition(QR_ERROR), records, strict));
    assertEquals(1, traces.size());
  }

  private RenderTrace traceOf(String definition, FormData data, boolean includesValues) throws IOException {
    List<RenderTrace> traces = new ArrayList<>();
    RenderOptions options = RenderOptions.builder().onRenderTrace(traces::add).traceValues(includesValues).build();
    renderer.render(definition(definition), List.of(data), options);
    assertEquals(1, traces.size());
    return traces.getFirst();
  }

  private static RenderOptions options(List<RenderTrace> traces) {
    return RenderOptions.builder().onRenderTrace(traces::add).build();
  }

  private static TraceEntry entry(RenderTrace trace, String id) {
    return trace.entries().stream().filter(entry -> id.equals(entry.componentId())).findFirst().orElseThrow();
  }

  private static FormDefinition definition(String json) {
    return new FormDefinition(Json.parseObject(json));
  }

  private static FormData data(String json) {
    return FormData.from(Json.parseObject(json));
  }

  private static FormData flowData(String title, int rows) {
    List<Map<String, Object>> lines =
        IntStream.range(0, rows).mapToObj(index -> Map.<String, Object>of("name", "品" + (index + 1))).toList();
    return new FormData(Map.of("title", title), Map.of("lines", lines));
  }
}
