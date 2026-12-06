package dev.paperloom.pdf.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.PaperloomPdf;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 字形を持たない書式の文字（ソフトハイフン・ゼロ幅スペース・異体字セレクタなど）。ブラウザは幅 0 で何も描かず、
 * 文字の間隔も足さない。Java は書体の .notdef の幅（1em）で測り、書体にあるソフトハイフンの字形を描いていた。
 */
class InvisibleCharactersTest {

  /** ソフトハイフン・ゼロ幅スペース・単語結合子・BOM・異体字セレクタ・IVS（U+E0100）。 */
  private static final String INVISIBLE = "­​⁠﻿️󠄀";

  private Path fonts;

  @BeforeEach
  void setUp() {
    fonts = fontDirectory();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
  }

  @Test
  void 書式の文字は幅も文字の間隔も持たない() throws IOException {
    TextStyle style = new TextStyle("gothic", false, 10, 1.2, 0.1);
    try (PDDocument document = new PDDocument();
        FontSession session = new FontSession(FontLibrary.fromDirectory(fonts), document)) {
      ShapedText plain = ShapedText.shape("A葛城", style, session);
      ShapedText marked = ShapedText.shape("A" + INVISIBLE + "葛" + INVISIBLE + "城", style, session);
      assertEquals(plain.widthPx(), marked.widthPx(), 1e-9);
      assertEquals(
          List.of(0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
          marked.glyphs().subList(1, 7).stream().map(ShapedText.Glyph::advancePx).toList());
    }
  }

  @Test
  void 書式の文字は描かない() throws IOException {
    FormDefinition definition =
        new FormDefinition(
            Json.parseObject(
                """
                {"formatVersion":1,"id":"t","version":1,"title":"t",
                 "paper":{"widthMm":100,"heightMm":50,"marginMm":5},"pagination":{"mode":"single"},"inputs":{},
                 "body":{"type":"box","children":[
                   {"type":"text","text":"AB%sCD","xMm":0,"yMm":0,"widthMm":80,"heightMm":10}]}}
                """
                    .formatted(INVISIBLE)));
    PaperloomPdf renderer = PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).build();
    byte[] pdf = renderer.render(definition, List.of(new FormData(Map.of(), Map.of())));
    try (PDDocument document = Loader.loadPDF(pdf)) {
      assertEquals("ABCD", new PDFTextStripper().getText(document).strip());
    }
  }

  @Test
  void 書式の文字は書体にない文字として数えない() {
    assertEquals(true, INVISIBLE.codePoints().allMatch(InvisibleCharacters::contains));
    assertEquals(false, InvisibleCharacters.contains('-'));
    assertEquals(false, InvisibleCharacters.contains(0x2065));
  }

  private static Path fontDirectory() {
    String value = System.getenv("PAPERLOOM_FONTS");
    if (value == null || value.isBlank()) {
      return null;
    }
    Path directory = Path.of(value);
    return Files.isDirectory(directory) ? directory : null;
  }
}
