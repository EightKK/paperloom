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

/** PaperloomPdf の描く手順（描ける領域のない用紙）。しおりの計算は DocumentOutlineTest。 */
class PaperloomPdfTest {

  @Test
  @Timeout(30)
  void 描ける領域のない_flow_の帳票も検証を止めれば描き終える() throws IOException {
    // 余白が用紙の高さの半分以上（検証では layout.out_of_bounds）。ページの高さが 0 以下になり、
    // 部品を送る先のページを作り続けてメモリを使い果たしていた。
    Path fonts = TestPaths.fonts();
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
