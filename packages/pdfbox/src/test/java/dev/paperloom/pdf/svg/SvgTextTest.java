package dev.paperloom.pdf.svg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.TestPaths;
import dev.paperloom.pdf.text.FontLibrary;
import dev.paperloom.pdf.text.FontSession;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * SVG の文字（text・tspan）の位置と、書体にない文字。位置の期待値は、同じ SVG を Chrome で描いたときの規則による。
 * 書体のフォルダ（PAPERLOOM_FONTS）があるときだけ動かす。既定のゴシックは、大きさ 20 の半角の字の幅が 10。
 */
class SvgTextTest {

  private static final String GRADIENT =
      "<defs><linearGradient id='g'><stop offset='0' stop-color='lime'/><stop offset='1' stop-color='blue'/></linearGradient></defs>";

  private Path fonts;

  @BeforeEach
  void setUp() {
    fonts = TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
  }

  @Test
  void 書体にない文字だけを飛ばしてほかの文字を描く() throws IOException {
    assertEquals("A@10,50 B@20,50 C@30,50", glyphs("<text x='10' y='50'>ABC🦄</text>"));
    assertEquals("A@10,50 B@20,50 C@30,50", glyphs("<text x='10' y='50'>AB\u200BC</text>"));
    assertEquals("葛@10,50 飾@30,50", glyphs("<text x='10' y='50'>葛\uDB40\uDD00飾</text>"));
  }

  @Test
  void 書体にない文字が先頭でも続きを描く() throws IOException {
    String drawn = glyphs("<text x='10' y='50'>🦄AB</text>");
    assertEquals("A,B", drawn.replaceAll("@\\S+", "").replace(' ', ','));
  }

  @Test
  void dy_の_em_を文字の大きさの倍数にする() throws IOException {
    assertEquals(
        "1@10,44 2@10,68", glyphs("<text x='10' y='20'><tspan x='10' dy='1.2em'>1</tspan><tspan x='10' dy='1.2em'>2</tspan></text>"));
  }

  @Test
  void 中央と右揃えは_tspan_をまたいだ全体の幅で揃える() throws IOException {
    assertEquals("1@80,50 2@90,50 3@100,50 4@110,50", glyphs("<text x='100' y='50' text-anchor='middle'>12<tspan>34</tspan></text>"));
    assertEquals("1@60,50 2@70,50 3@80,50 4@90,50", glyphs("<text x='100' y='50' text-anchor='end'>12<tspan>34</tspan></text>"));
  }

  @Test
  void x_を書いた_tspan_は行ごとに揃える() throws IOException {
    assertEquals(
        "1@90,50 2@100,50 3@95,70",
        glyphs("<text text-anchor='middle'><tspan x='100' y='50'>12</tspan><tspan x='100' y='70'>3</tspan></text>"));
  }

  @Test
  void 最初の_dx_は揃える幅に含めない() throws IOException {
    assertEquals("1@95,50 2@105,50", glyphs("<text x='100' y='50' dx='5' text-anchor='middle'>12</text>"));
  }

  @Test
  void y_だけの指定は揃える前の位置から続ける() throws IOException {
    assertEquals(
        "1@90,50 2@100,50 3@110,80 4@120,80",
        glyphs("<text x='100' y='50' text-anchor='middle'>12<tspan y='80'>34</tspan></text>"));
  }

  @Test
  void 前後の空白を除き間の空白は1つにする() throws IOException {
    assertEquals("1@10,50 2@20,50", glyphs("<text x='10' y='50'>\n   12\n  </text>"));
    assertEquals("1@10,50 2@30,50", glyphs("<text x='10' y='50'><tspan>1</tspan>\n  <tspan>2</tspan></text>"));
    assertEquals("1@80,50 2@90,50", glyphs("<text x='100' y='50' text-anchor='end'>\n  12\n  </text>"));
  }

  @Test
  void 表示しない_tspan_は詰め隠した_tspan_は幅を空ける() throws IOException {
    assertEquals("1@10,50 3@20,50", glyphs("<text x='10' y='50'>1<tspan display='none'>2</tspan><tspan>3</tspan></text>"));
    assertEquals("1@10,50 3@30,50", glyphs("<text x='10' y='50'>1<tspan visibility='hidden'>2</tspan><tspan>3</tspan></text>"));
  }

  @Test
  void グラデーションの塗りの文字は字形で切り抜いて塗る() throws IOException {
    String content = content(GRADIENT + "<text x='10' y='50' fill='url(#g)'>AB</text>");
    assertTrue(content.contains("7 Tr"), content);
    assertTrue(content.contains(" sh"), content);
    assertEquals("A@10,50 B@20,50", glyphs(GRADIENT + "<text x='10' y='50' fill='url(#g)'>AB</text>"));
  }

  @Test
  void 描く文字のないグラデーションの文字は何も塗らない() throws IOException {
    assertFalse(content(GRADIENT + "<text x='10' y='50' fill='url(#g)'>​</text>").contains(" sh"));
  }

  @Test
  void 線だけの文字と塗りと線の文字を描く() throws IOException {
    String stroked = content("<text x='10' y='50' fill='none' stroke='red' stroke-width='2'>A</text>");
    assertTrue(stroked.contains("1 Tr") && stroked.contains("1 0 0 RG") && stroked.contains("2 w"), stroked);
    assertTrue(content("<text x='10' y='50' stroke='red'>A</text>").contains("2 Tr"));
    // 線のグラデーションは、最初の色で引く。
    assertTrue(content(GRADIENT + "<text x='10' y='50' stroke='url(#g)'>A</text>").contains("0 1 0 RG"));
  }

  /** SVG を描いた PDF の命令。 */
  private String content(String body) throws IOException {
    try (PDDocument document = new PDDocument();
        FontSession session = new FontSession(FontLibrary.fromDirectory(fonts), document);
        InputStream input = renderer(body, document, session).toForm().getContentStream().createInputStream()) {
      return new String(input.readAllBytes(), StandardCharsets.ISO_8859_1);
    }
  }

  private static SvgRenderer renderer(String body, PDDocument document, FontSession session) {
    String svg = "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 200 200' font-size='20'>" + body + "</svg>";
    return SvgRenderer.parse(svg.getBytes(StandardCharsets.UTF_8), document, session);
  }

  /** 描いた文字と、ベースラインの左端の位置（SVG の座標）を「文字@x,y」で並べる。空白は除く。 */
  private String glyphs(String body) throws IOException {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    try (PDDocument document = new PDDocument();
        FontSession session = new FontSession(FontLibrary.fromDirectory(fonts), document)) {
      PDPage page = new PDPage(new PDRectangle(200, 200));
      document.addPage(page);
      try (PDPageContentStream content = new PDPageContentStream(document, page)) {
        content.drawForm(renderer(body, document, session).toForm());
      }
      document.save(output);
    }
    List<String> glyphs = new ArrayList<>();
    try (PDDocument document = Loader.loadPDF(output.toByteArray())) {
      new PDFTextStripper() {
        @Override
        protected void processTextPosition(TextPosition text) {
          if (!text.getUnicode().isBlank()) {
            glyphs.add(text.getUnicode() + "@" + Math.round(text.getX()) + "," + Math.round(text.getY()));
          }
        }
      }.getText(document);
    }
    return String.join(" ", glyphs);
  }
}
