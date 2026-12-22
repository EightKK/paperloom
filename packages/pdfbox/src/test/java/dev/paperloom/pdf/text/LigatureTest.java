package dev.paperloom.pdf.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.TestPaths;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * ffi・fi などを合字の1字に置き換えないこと。合字にすると PDF から文字を抽出（検索・コピー）できず、1文字ずつ測った
 * 幅とも合わなくなって、右揃え・中央揃えの位置がずれる。書体のフォルダ（PAPERLOOM_FONTS）があるときだけ動かす。
 */
class LigatureTest {

  private static final String TEXT = "office Certificate ffl fi";
  private static final int SIZE_PT = 20;

  @ParameterizedTest
  @ValueSource(strings = {"gothic", "mincho", "pgothic", "pmincho", "oldmincho", "rounded"})
  void 合字にせず1文字ずつ描く(String fontKey) throws IOException {
    Path fonts = TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    double expectedWidth;
    try (PDDocument document = new PDDocument();
        FontSession session = new FontSession(FontLibrary.fromDirectory(fonts), document)) {
      FontFace face = session.face(fontKey, false);
      expectedWidth = TEXT.chars().mapToDouble(face::advanceEm).sum() * SIZE_PT;
      PDPage page = new PDPage();
      document.addPage(page);
      try (PDPageContentStream content = new PDPageContentStream(document, page)) {
        content.beginText();
        content.setFont(face.pdfFont(), SIZE_PT);
        content.newLineAtOffset(0, 300);
        content.showText(TEXT + "|");
        content.endText();
      }
      document.save(output);
    }
    List<TextPosition> glyphs = glyphs(output.toByteArray());
    assertEquals(TEXT + "|", String.join("", glyphs.stream().map(TextPosition::getUnicode).toList()));
    assertEquals(expectedWidth, glyphs.get(glyphs.size() - 1).getX(), 0.2);
  }

  private static List<TextPosition> glyphs(byte[] pdf) throws IOException {
    List<TextPosition> glyphs = new ArrayList<>();
    try (PDDocument document = Loader.loadPDF(pdf)) {
      new PDFTextStripper() {
        @Override
        protected void processTextPosition(TextPosition text) {
          glyphs.add(text);
        }
      }.getText(document);
    }
    return glyphs;
  }
}
