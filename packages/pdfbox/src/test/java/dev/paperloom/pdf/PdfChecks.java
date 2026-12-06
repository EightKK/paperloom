package dev.paperloom.pdf;

import static dev.paperloom.pdf.CheckDefinitions.object;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.text.FontLibrary;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * {@link LibraryCheck} の確認のうち、書体を使って作例を PDF にするもの（複数の帳票のまとめ、分割、PDF/A、暗号化、縦書き、
 * SVG の文字の書体の埋め込み、row の中の表）。
 */
final class PdfChecks {

  private PdfChecks() {}

  static void rendering(CheckResults results, Path fonts, Path samples) throws Exception {
    PaperloomPdf renderer =
        PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assetDirectory(samples).build();
    FormDefinition definition = DefinitionLoader.load(samples.resolve("definitions/item-label-v2.json"));
    List<FormData> records = FormData.listFromFile(samples.resolve("data/item-label-batch.json"));
    byte[] pdf = renderer.render(definition, records);
    try (PDDocument document = Loader.loadPDF(pdf)) {
      results.check("現品票のページ数", document.getNumberOfPages(), records.size());
      String text = new PDFTextStripper().getText(document);
      results.check("現品票の文字", text.contains("TAG-261204-017") && text.contains("1,250 個"), true);
    }
    FormDefinition variant = DefinitionLoader.load(samples.resolve("definitions/format-demo-b-v1.json"));
    results.check("派生定義の書式", variant.formats().containsKey("date"), true);
    Path output = Files.createTempFile("paperloom-check", ".pdf");
    Files.write(output, pdf);
    System.out.println("確認用の PDF: " + output);
  }

  /** 複数の帳票・分割・PDF/A・暗号化・縦書き・flow・SVG の下地。 */
  static void documents(CheckResults results, Path fonts, Path samples) throws Exception {
    PaperloomPdf renderer =
        PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assetDirectory(samples).build();
    FormDefinition estimate = DefinitionLoader.load(samples.resolve("definitions/estimate-v1.json"));
    List<FormData> estimateData = FormData.listFromFile(samples.resolve("data/estimate.json"));
    FormDefinition bom = DefinitionLoader.load(samples.resolve("definitions/bom-list-v1.json"));
    List<FormData> bomData = FormData.listFromFile(samples.resolve("data/bom-list.json"));
    FormDefinition certificate = DefinitionLoader.load(samples.resolve("definitions/pass-certificate-v1.json"));
    List<FormData> certificateData = FormData.listFromFile(samples.resolve("data/pass-certificate.json"));

    byte[] combined =
        renderer.renderAll(
            List.of(FormJob.of(estimate, estimateData), FormJob.of(bom, bomData), FormJob.of(certificate, certificateData)),
            RenderOptions.builder().title("まとめて印刷").build());
    try (PDDocument document = Loader.loadPDF(combined)) {
      results.check("まとめた PDF のページ数", document.getNumberOfPages(), 1 + 3 + 2);
      results.check("まとめた PDF の題名", document.getDocumentInformation().getTitle(), "まとめて印刷");
      String text = new PDFTextStripper().getText(document);
      results.check("flow の帳票のページ番号は帳票ごと", text.contains("3 / 3") && !text.contains("6 / 6"), true);
    }

    List<byte[]> each = renderer.renderEach(certificate, certificateData, RenderOptions.DEFAULT);
    results.check("1件ずつの PDF の数", each.size(), certificateData.size());

    byte[] archived = renderer.render(estimate, estimateData, RenderOptions.builder().pdfA(true).author("経理部").build());
    try (PDDocument document = Loader.loadPDF(archived)) {
      String xmp = new String(document.getDocumentCatalog().getMetadata().toByteArray(), StandardCharsets.UTF_8);
      results.check("PDF/A の印", xmp.contains("<pdfaid:part>2</pdfaid:part>") && xmp.contains("<pdfaid:conformance>B</pdfaid:conformance>"), true);
      results.check("PDF/A の作成者", xmp.contains("経理部") && "経理部".equals(document.getDocumentInformation().getAuthor()), true);
      results.check("PDF/A の出力インテント", document.getDocumentCatalog().getOutputIntents().size(), 1);
    }

    byte[] protectedPdf =
        renderer.render(
            estimate,
            estimateData,
            RenderOptions.builder()
                .protection(PdfProtection.builder().userPassword("1234").allowCopying(false).build())
                .build());
    try (PDDocument document = Loader.loadPDF(protectedPdf, "1234")) {
      results.check("暗号化", document.isEncrypted(), true);
      results.check("複製の禁止", document.getCurrentAccessPermission().canExtractContent(), false);
      results.check("印刷は許す", document.getCurrentAccessPermission().canPrint(), true);
    }
    try {
      RenderOptions.builder().pdfA(true).protection(PdfProtection.builder().build()).build();
      results.fail("PDF/A と暗号化を一緒に指定しても例外になりませんでした");
    } catch (IllegalStateException expected) {
      results.pass();
    }

    try (PDDocument document = Loader.loadPDF(renderer.render(certificate, certificateData))) {
      String text = new PDFTextStripper().getText(document);
      results.check("縦書きの文字", text.contains("合") && text.contains("格"), true);
    }
    svgOnlyFont(results, fonts);
    tableInRow(results, fonts);
  }

  /** row の中の stack に置いた表を、途中で分けずに描く（図の横の工具の一覧など）。 */
  private static void tableInRow(CheckResults results, Path fonts) throws Exception {
    PaperloomPdf renderer = PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).build();
    FormDefinition definition =
        new FormDefinition(
            object(
                "{\"formatVersion\":1,\"id\":\"tableInRow\",\"version\":1,\"title\":\"row の中の表\","
                    + "\"paper\":{\"widthMm\":210,\"heightMm\":148,\"marginMm\":10},\"pagination\":{\"mode\":\"flow\"},"
                    + "\"inputs\":{\"lists\":{\"tools\":{\"fields\":{\"name\":{\"type\":\"string\"}}}}},"
                    + "\"body\":{\"type\":\"stack\",\"children\":[{\"type\":\"row\",\"gapMm\":4,\"children\":["
                    + "{\"type\":\"text\",\"text\":\"図\",\"widthMm\":60},"
                    + "{\"type\":\"stack\",\"weight\":1,\"children\":[{\"type\":\"table\",\"source\":\"tools\","
                    + "\"columns\":[{\"header\":\"名称\",\"field\":\"name\",\"weight\":1}]}]}]},"
                    + "{\"type\":\"text\",\"text\":\"表の下\"}]}}"));
    List<Map<String, Object>> tools = List.of(Map.of("name", "荒加工バイト"), Map.of("name", "ノギス"));
    try (PDDocument document =
        Loader.loadPDF(renderer.render(definition, List.of(new FormData(Map.of(), Map.of("tools", tools)))))) {
      String text = new PDFTextStripper().getText(document);
      results.check("row の中の表の行", text.contains("荒加工バイト") && text.contains("ノギス"), true);
      results.check("row の中の表の高さ（下の部品が重ならない）",
          text.indexOf("ノギス") >= 0 && text.indexOf("表の下") > text.indexOf("ノギス"), true);
    }
  }

  /** SVG の文字にだけ使った書体も、PDF に埋め込まれる（帳票の文字では使っていない明朝の太字）。 */
  private static void svgOnlyFont(CheckResults results, Path fonts) throws Exception {
    byte[] svg =
        ("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 200 60\">"
                + "<text x=\"10\" y=\"38\" font-size=\"20\" font-weight=\"bold\" font-family=\"serif\">明朝の太字</text></svg>")
            .getBytes(StandardCharsets.UTF_8);
    PaperloomPdf renderer =
        PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assets(path -> svg).build();
    FormDefinition definition =
        new FormDefinition(
            object(
                "{\"formatVersion\":1,\"id\":\"svgFont\",\"version\":1,\"title\":\"SVG の文字\","
                    + "\"paper\":{\"widthMm\":100,\"heightMm\":50,\"marginMm\":5},"
                    + "\"pagination\":{\"mode\":\"single\"},\"inputs\":{},\"font\":\"gothic\","
                    + "\"body\":{\"type\":\"box\",\"children\":["
                    + "{\"type\":\"image\",\"src\":\"images/t.svg\",\"xMm\":0,\"yMm\":0,\"widthMm\":80,\"heightMm\":24}]}}"));
    try (PDDocument document = Loader.loadPDF(renderer.render(definition, List.of(new FormData(Map.of(), Map.of()))))) {
      results.check("SVG の文字", new PDFTextStripper().getText(document).trim(), "明朝の太字");
      List<String> notEmbedded = new ArrayList<>();
      var xobjects = document.getPage(0).getResources();
      for (COSName name : xobjects.getXObjectNames()) {
        if (xobjects.getXObject(name) instanceof PDFormXObject form) {
          for (COSName fontName : form.getResources().getFontNames()) {
            var font = form.getResources().getFont(fontName);
            if (!font.isEmbedded()) {
              notEmbedded.add(font.getName());
            }
          }
        }
      }
      results.check("SVG の文字の書体を埋め込む", notEmbedded, List.of());
    }
  }
}
