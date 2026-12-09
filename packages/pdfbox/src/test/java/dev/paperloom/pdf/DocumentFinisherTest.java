package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.text.FontLibrary;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

/** 文書の情報と PDF/A の XMP。XML に書けない文字が題名や作成者に入っても、XMP が読めること。 */
class DocumentFinisherTest {

  @Test
  void stripsCharactersXmlCannotHold() {
    assertEquals("ab\t\n\rc", DocumentFinisher.stripInvalidXmlChars("a\u0000b\t\n\r\u000b\u000c\u0001c￾￿"));
    assertEquals("a😀b", DocumentFinisher.stripInvalidXmlChars("a😀\uD800b\uDC00"));
    assertEquals("見積書", DocumentFinisher.stripInvalidXmlChars("見積書"));
  }

  @Test
  void pdfaXmpIsWellFormedAndMatchesInfo() throws Exception {
    Path fonts = TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    Path forms = TestPaths.samples();
    PaperloomPdf renderer =
        PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assetDirectory(forms).build();
    FormDefinition definition = DefinitionLoader.load(forms.resolve("definitions/item-label-v2.json"));
    List<FormData> records = FormData.listFromFile(forms.resolve("data/item-label-batch.json"));
    byte[] pdf =
        renderer.render(
            definition,
            records,
            RenderOptions.builder().pdfA(true).title("Summary\fCopy").author("経理\u0001部").build());
    try (PDDocument document = Loader.loadPDF(pdf)) {
      byte[] xmp = document.getDocumentCatalog().getMetadata().toByteArray();
      Document parsed = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(xmp));
      String xmpTitle = parsed.getElementsByTagName("rdf:li").item(0).getTextContent();
      assertEquals("SummaryCopy", xmpTitle);
      assertEquals(xmpTitle, document.getDocumentInformation().getTitle());
      assertEquals("経理部", document.getDocumentInformation().getAuthor());
    }
  }
}
