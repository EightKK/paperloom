package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.text.FontLibrary;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * どの書体にもない文字は、幅だけ空けて描かないので、印刷物から文字が欠ける。欠けたことを render.missing_glyph（エラー）で
 * 知らせ、strict では PDF を作らない。書体のフォルダ（PAPERLOOM_FONTS）があるときだけ動かす。
 */
class MissingGlyphTest {

  private static final String CODE = "render.missing_glyph";
  private static final String EMOJI = "😀";
  private static final String SVG =
      "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 100 20\"><text x=\"0\" y=\"15\">印😀</text></svg>";

  private PaperloomPdf renderer;

  @BeforeEach
  void setUp() {
    Path fonts = TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    renderer =
        PaperloomPdf.builder()
            .fonts(FontLibrary.fromDirectory(fonts))
            .assets(src -> src.endsWith(".svg") ? SVG.getBytes(StandardCharsets.UTF_8) : null)
            .build();
  }

  @Test
  void 描けない文字を部品の場所と文字で知らせ_strict_でなければ_PDF_を作る() {
    List<RenderIssue> issues = new ArrayList<>();
    byte[] pdf =
        renderer.render(
            single("{\"id\":\"name\",\"type\":\"text\",\"field\":\"v\"," + BOX + "}"),
            values("部品" + EMOJI + EMOJI),
            RenderOptions.builder().onRenderIssue(issues::add).build());
    assertTrue(pdf.length > 0);
    assertEquals(1, issues.size());
    RenderIssue issue = issues.getFirst();
    assertTrue(issue.isError());
    assertEquals(CODE, issue.issue().code());
    assertEquals("/body/children/0", issue.issue().path());
    assertEquals("name", issue.issue().componentId());
    assertTrue(issue.issue().message().contains("「😀」（U+1F600）"), issue.issue().message());
    assertEquals(1, issue.issue().message().split("U\\+1F600", -1).length - 1, "同じ文字は1回だけ書く");
  }

  @Test
  void strict_では出力先に何も書かずに止める() {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    RenderException error =
        assertThrows(
            RenderException.class,
            () -> renderer.render(single(TEXT_FIELD), values(EMOJI), RenderOptions.builder().strict(true).build(), output));
    assertEquals(0, output.size());
    assertEquals(List.of(CODE), error.issues().stream().map(issue -> issue.issue().code()).toList());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"type\":\"text\",\"text\":\"固定😀\"," + BOX + "}",
        "{\"type\":\"text\",\"field\":\"v\",\"prefix\":\"😀\"," + BOX + "}",
        "{\"type\":\"text\",\"text\":\"縦😀\",\"writingMode\":\"vertical\"," + BOX + "}",
        "{\"type\":\"text\",\"text\":\"桁😀\",\"cells\":{\"count\":5}," + BOX + "}",
        "{\"type\":\"image\",\"src\":\"images/stamp.svg\"," + BOX + "}",
      })
  void 値の検証では分からない文言や画像の中の文字も_部品の場所で知らせる(String component) {
    assertEquals(List.of("/body/children/0"), paths(single(component), values("あ")));
  }

  @Test
  void 透かしの文字も知らせる() {
    assertEquals(
        List.of("/watermark"),
        paths(definition("{\"mode\":\"single\"}", "\"watermark\":{\"text\":\"見本😀\"},", box(TEXT_FIELD)), values("あ")));
  }

  @Test
  void 流し込みの表は_見出しと行の文字を列の場所で_文字が違えば別に知らせる() {
    FormDefinition definition =
        definition(
            "{\"mode\":\"flow\"}",
            "",
            "{\"type\":\"stack\",\"children\":[{\"type\":\"table\",\"source\":\"lines\",\"columns\":["
                + "{\"header\":\"番号😀\",\"field\":\"a\",\"weight\":1},{\"header\":\"品名\",\"field\":\"b\",\"weight\":1}]}]}");
    List<RenderIssue> issues = issues(definition, lines("品", "名😀", "品", "名🚀", "品", "別🚀"));
    assertEquals(
        List.of("/body/children/0/columns/0", "/body/children/0/columns/1", "/body/children/0/columns/1"),
        issues.stream().map(issue -> issue.issue().path()).toList());
    assertTrue(issues.getLast().issue().message().contains("🚀"));
  }

  @Test
  void 固定行数の表も_見出しと行の文字を列の場所で知らせる() {
    FormDefinition definition =
        definition(
            "{\"mode\":\"fixedRows\",\"list\":\"lines\",\"rowsPerPage\":2}",
            "",
            box(
                "{\"type\":\"fixedTable\",\"source\":\"lines\",\"xMm\":0,\"yMm\":0,\"rowHeightMm\":8,\"columns\":["
                    + "{\"header\":\"番号😀\",\"field\":\"a\",\"widthMm\":30},{\"header\":\"品名\",\"field\":\"b\",\"widthMm\":30}]}"));
    assertEquals(
        List.of("/body/children/0/columns/0", "/body/children/0/columns/1"), paths(definition, lines("品", "名😀")));
  }

  @Test
  void ほかの書体で描ける文字と_字形のいらない文字は_strict_でも止めない() {
    // ✓ は帳票の書体（丸ゴシック）になく、読み込んだほかの書体で描く。ゼロ幅スペース・異体字セレクタ・特殊な幅の空白は、欠けても見た目が変わらない。
    for (String value : List.of("✓", "A\u200bB\ufe0f", "A\u2003B\u00a0C\u3000D")) {
      byte[] pdf = renderer.render(single(ROUNDED_FIELD), values(value), RenderOptions.builder().strict(true).build());
      assertTrue(pdf.length > 0, value);
    }
  }

  @Test
  void 描けない部品の印の文は_重ねて知らせない() {
    List<RenderIssue> issues =
        issues(single("{\"type\":\"barcode\",\"symbology\":\"code128\",\"field\":\"v\"," + BOX + "}"), values(EMOJI));
    assertEquals(List.of("render.barcode_invalid"), issues.stream().map(issue -> issue.issue().code()).toList());
    assertFalse(issues.isEmpty());
  }

  private static final String BOX = "\"xMm\":0,\"yMm\":0,\"widthMm\":40,\"heightMm\":20";
  private static final String TEXT_FIELD = "{\"type\":\"text\",\"field\":\"v\"," + BOX + "}";

  private static final String ROUNDED_FIELD = "{\"type\":\"text\",\"field\":\"v\",\"font\":\"rounded\"," + BOX + "}";

  private List<String> paths(FormDefinition definition, List<FormData> records) {
    return issues(definition, records).stream()
        .peek(issue -> assertEquals(CODE, issue.issue().code()))
        .map(issue -> issue.issue().path())
        .toList();
  }

  private List<RenderIssue> issues(FormDefinition definition, List<FormData> records) {
    List<RenderIssue> issues = new ArrayList<>();
    renderer.render(definition, records, RenderOptions.builder().onRenderIssue(issues::add).build());
    return issues;
  }

  private static FormDefinition single(String component) {
    return definition("{\"mode\":\"single\"}", "", box(component));
  }

  private static String box(String component) {
    return "{\"type\":\"box\",\"children\":[" + component + "]}";
  }

  private static FormDefinition definition(String pagination, String extra, String body) {
    return new FormDefinition(
        Json.parseObject(
            "{\"formatVersion\":1,\"id\":\"glyph\",\"version\":1,\"title\":\"字形\","
                + "\"paper\":{\"widthMm\":80,\"heightMm\":60,\"marginMm\":0},\"pagination\":" + pagination + "," + extra
                + "\"inputs\":{\"values\":{\"v\":{\"type\":\"string\"}},\"lists\":{\"lines\":{\"fields\":"
                + "{\"a\":{\"type\":\"string\"},\"b\":{\"type\":\"string\"}}}}},\"body\":" + body + "}"));
  }

  private static List<FormData> values(String value) {
    return List.of(new FormData(Map.of("v", value), Map.of()));
  }

  /** 列 a・b の値を、行の順に並べたもの。 */
  private static List<FormData> lines(String... cells) {
    List<Map<String, Object>> rows = new ArrayList<>();
    for (int index = 0; index < cells.length; index += 2) {
      rows.add(Map.of("a", cells[index], "b", cells[index + 1]));
    }
    return List.of(new FormData(Map.of(), Map.of("lines", rows)));
  }
}
