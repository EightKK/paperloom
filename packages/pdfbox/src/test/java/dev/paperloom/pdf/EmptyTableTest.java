package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.text.FontLibrary;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;

/** 一覧が空の表。文言（emptyText）は表の幅いっぱいの1つのセルに置くので、列の間の縦線を文言に重ねない（ブラウザと同じ）。 */
class EmptyTableTest {

  private static final int DPI = 254;

  @Test
  void 空の表の文言の行には_列の間の縦線を引かない() throws IOException {
    Path fonts = TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    FormDefinition definition =
        new FormDefinition(
            Json.parseObject(
                """
                {"formatVersion":1,"id":"empty","version":1,"title":"空の表",
                 "paper":{"widthMm":100,"heightMm":60,"marginMm":0},"pagination":{"mode":"flow"},
                 "inputs":{"lists":{"lines":{"fields":{"name":{"type":"string"}}}}},
                 "body":{"type":"stack","children":[
                   {"type":"table","source":"lines","borders":"all","emptyText":"-","columns":[
                     {"header":"A","field":"name","weight":1},{"header":"B","field":"name","weight":1}]}]}}
                """));
    PaperloomPdf renderer = PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).build();
    byte[] pdf = renderer.render(definition, List.of(new FormData(Map.of(), Map.of("lines", List.of()))));
    try (PDDocument document = Loader.loadPDF(pdf)) {
      BufferedImage image = new PDFRenderer(document).renderImageWithDPI(0, DPI);
      // 列の境目（x = 50mm）を上から見る。横の罫線は x = 30mm も黒いので、縦線だけを数えられる。
      int runs = 0;
      boolean wasLine = false;
      for (int y = 0; y < image.getHeight(); y++) {
        boolean isLine = isDark(image, 500, y) && !isDark(image, 300, y);
        runs += isLine && !wasLine ? 1 : 0;
        wasLine = isLine;
      }
      assertEquals(1, runs, "縦線を引いた行の数（見出しだけ）");
    }
  }

  /** 細い線が画素の境目にかかってもよいよう、左右の画素も見る。 */
  private static boolean isDark(BufferedImage image, int x, int y) {
    return IntStream.rangeClosed(x - 2, x + 2).anyMatch(at -> (image.getRGB(at, y) & 0xFF) < 160);
  }
}
