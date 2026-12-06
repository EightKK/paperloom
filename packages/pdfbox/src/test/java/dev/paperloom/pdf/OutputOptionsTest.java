package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.text.FontLibrary;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 出力の指定：しおり（bookmarks・bookmarkField）と、ほかの PDF をつなぐ（appendPdf）。
 * 作例の帳票を描くので、書体のフォルダ（PAPERLOOM_FONTS）があるときだけ動かす。
 */
class OutputOptionsTest {

  private PaperloomPdf renderer;
  private FormDefinition labels;
  private List<FormData> labelRecords;
  private FormDefinition deliveryNote;
  private List<FormData> deliveryRecords;

  @BeforeEach
  void setUp() {
    Path fonts = LibraryCheckTest.TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    Path forms = LibraryCheckTest.TestPaths.samples();
    renderer = PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assetDirectory(forms).build();
    labels = DefinitionLoader.load(forms.resolve("definitions/item-label-v2.json"));
    labelRecords = FormData.listFromFile(forms.resolve("data/item-label-batch.json"));
    deliveryNote = DefinitionLoader.load(forms.resolve("definitions/delivery-note-v1.json"));
    deliveryRecords = FormData.listFromFile(forms.resolve("data/delivery-note-long.json"));
  }

  @Test
  void 帳票が1つなら件ごとのしおりを最上位に並べ題名を項目の値にする() throws IOException {
    byte[] pdf =
        renderer.render(labels, labelRecords, RenderOptions.builder().bookmarkField("itemCode").build());
    try (PDDocument document = Loader.loadPDF(pdf)) {
      assertEquals(
          List.of("NTC-10K-3435 → 0", "NTC-47K-3950 → 1", "SA-0603-12V → 2"),
          outline(document, document.getDocumentCatalog().getDocumentOutline()));
    }
  }

  @Test
  void 複数の帳票は帳票ごとのしおりの下に並べつないだPDFにもしおりを付ける() throws IOException {
    byte[] terms = blankPdf(2);
    byte[] pdf =
        renderer.renderAll(
            List.of(FormJob.of(labels, labelRecords), FormJob.of(deliveryNote, deliveryRecords)),
            RenderOptions.builder().bookmarks(true).appendPdf("取引約款", terms).build());
    try (PDDocument document = Loader.loadPDF(pdf)) {
      int deliveryPages = document.getNumberOfPages() - 3 - 2;
      List<String> titles = outline(document, document.getDocumentCatalog().getDocumentOutline());
      assertEquals(
          List.of(
              "現品票 → 0",
              "  1 件目 → 0",
              "  2 件目 → 1",
              "  3 件目 → 2",
              "納品書 → 3",
              "  1 件目 → 3",
              "取引約款 → " + (3 + deliveryPages)),
          titles);
    }
  }

  @Test
  void しおりを付けなければつないだページだけが増える() throws IOException {
    byte[] pdf =
        renderer.render(labels, labelRecords, RenderOptions.builder().appendPdf("図面", blankPdf(1)).build());
    try (PDDocument document = Loader.loadPDF(pdf)) {
      assertEquals(4, document.getNumberOfPages());
      assertNull(document.getDocumentCatalog().getDocumentOutline());
    }
  }

  @Test
  void PDFとして読めないものはつなげない() {
    RenderOptions options = RenderOptions.builder().appendPdf("壊れた PDF", new byte[] {1, 2, 3}).build();
    assertThrows(IllegalArgumentException.class, () -> renderer.render(labels, labelRecords, options));
  }

  /** しおりの題名と指すページ（0 から）。子は2文字下げる。 */
  private static List<String> outline(PDDocument document, PDOutlineNode node) throws IOException {
    List<String> titles = new ArrayList<>();
    for (PDOutlineItem item : node.children()) {
      PDPageDestination destination = (PDPageDestination) item.getDestination();
      titles.add(item.getTitle() + " → " + document.getPages().indexOf(destination.getPage()));
      for (String child : outline(document, item)) {
        titles.add("  " + child);
      }
    }
    return titles;
  }

  static byte[] blankPdf(int pages) throws IOException {
    try (PDDocument document = new PDDocument()) {
      for (int index = 0; index < pages; index++) {
        document.addPage(new PDPage(PDRectangle.A4));
      }
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      document.save(output);
      return output.toByteArray();
    }
  }
}
