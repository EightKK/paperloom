package dev.paperloom.pdf;

import dev.paperloom.pdf.barcode.Barcode;
import dev.paperloom.pdf.barcode.BarcodeException;
import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.pagination.Paginator;
import dev.paperloom.pdf.pagination.RenderPage;
import dev.paperloom.pdf.text.FontLibrary;
import dev.paperloom.pdf.values.Conditions;
import dev.paperloom.pdf.values.RenderScope;
import dev.paperloom.pdf.values.ValueFormatter;
import dev.paperloom.pdf.values.ValueResolver;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * ライブラリの動作の確認。java コマンドだけでも動かせる（mvn test では LibraryCheckTest から動く）。
 *
 * <pre>
 * java -cp （クラスパス） dev.paperloom.pdf.LibraryCheck [フォントのフォルダ] [作例のフォルダ]
 * </pre>
 *
 * フォントと作例のフォルダを渡すと、作例を PDF にする確認もする。失敗が1つでもあれば終了コード 1 で終わる。
 */
public final class LibraryCheck {

  private static final List<String> failures = new ArrayList<>();
  private static int passed;

  private LibraryCheck() {}

  public static void main(String[] arguments) throws Exception {
    Path fonts = arguments.length >= 2 ? Path.of(arguments[0]) : null;
    Path samples = arguments.length >= 2 ? Path.of(arguments[1]) : null;
    List<String> result = run(fonts, samples);
    System.out.println("成功 " + passed + " 件、失敗 " + result.size() + " 件");
    result.forEach(failure -> System.out.println("  失敗: " + failure));
    System.exit(result.isEmpty() ? 0 : 1);
  }

  /**
   * すべての確認をして、失敗の一覧を返す。
   *
   * @param fonts フォントのフォルダ。null なら、PDF にする確認をしない
   * @param samples 作例のフォルダ（examples/business-app/forms）
   */
  static synchronized List<String> run(Path fonts, Path samples) throws Exception {
    failures.clear();
    passed = 0;
    formats();
    conditions();
    references();
    pagination();
    barcodes();
    copies();
    validation();
    webp();
    if (fonts != null && samples != null) {
      rendering(fonts, samples);
      documents(fonts, samples);
    }
    return List.copyOf(failures);
  }

  private static void formats() {
    Map<String, JsonObject> named = Map.of("date", object("{\"type\":\"date\",\"pattern\":\"yyyy/MM/dd\"}"));
    check("数値の3桁区切り", format(1250, "{\"format\":{\"type\":\"number\"},\"suffix\":\" 個\"}"), "1,250 個");
    check("小数2桁", format(1250.5, "{\"format\":{\"type\":\"number\",\"fractionDigits\":2}}"), "1,250.50");
    check("四捨五入", format(2.345, "{\"format\":{\"type\":\"number\",\"fractionDigits\":2}}"), "2.35");
    check("負の数（△）", format(-300, "{\"format\":{\"type\":\"number\",\"negative\":\"triangle\"}}"), "△300");
    check("0埋め", format(123, "{\"format\":{\"type\":\"number\",\"minIntegerDigits\":5,\"grouping\":false}}"), "00123");
    check("小数の既定（6桁まで）", format(0.1 + 0.2, "{\"format\":{\"type\":\"number\"}}"), "0.3");
    check("日付（日本語の曜日）",
        format("2026-12-04", "{\"format\":{\"type\":\"date\",\"pattern\":\"yyyy年M月d日（EEE）\"}}"), "2026年12月4日（金）");
    check("日付（英語の月名）",
        format("2026-12-04", "{\"format\":{\"type\":\"date\",\"pattern\":\"MMM d, yyyy\",\"locale\":\"en\"}}"), "Dec 4, 2026");
    check("日付（和暦）",
        format("2026-12-04", "{\"format\":{\"type\":\"date\",\"pattern\":\"yyyy年M月\",\"calendar\":\"japanese\"}}"), "令和8年12月");
    check("名前付きの書式", ValueFormatter.format("2026-12-04", object("{\"format\":\"date\"}"), named), "2026/12/04");
    check("桁そろえ", format("123", "{\"format\":{\"type\":\"text\",\"padStart\":{\"length\":6}}}"), "000123");
    check("対応表", format(1, "{\"format\":{\"type\":\"map\",\"entries\":{\"1\":\"出荷済\"}}}"), "出荷済");
    check("対応表にない値", format(9, "{\"format\":{\"type\":\"map\",\"entries\":{\"1\":\"出荷済\"},\"fallback\":\"-\"}}"), "-");
    check("空の値", format(null, "{\"prefix\":\"¥\",\"emptyText\":\"—\"}"), "—");
    check("整数として持つ小数", format(3.0, "{}"), "3");
  }

  private static void conditions() {
    RenderScope scope = scope(Map.of("coolType", "chilled", "priority", 1, "dueDate", "2026-12-10"), List.of());
    check("equals（数と文字）", Conditions.evaluate(object("{\"field\":\"priority\",\"equals\":\"1\"}"), scope), true);
    check("isEmpty: false", Conditions.evaluate(object("{\"field\":\"coolType\",\"isEmpty\":false}"), scope), true);
    check("ない項目は空", Conditions.evaluate(object("{\"field\":\"memo\",\"isEmpty\":true}"), scope), true);
    check("in", Conditions.evaluate(object("{\"field\":\"coolType\",\"in\":[\"frozen\",\"chilled\"]}"), scope), true);
    check("日付の大小", Conditions.evaluate(object("{\"field\":\"dueDate\",\"lessThan\":\"2026-12-31\"}"), scope), true);
    check("空の値は大小が成り立たない", Conditions.evaluate(object("{\"field\":\"memo\",\"lessThan\":\"z\"}"), scope), false);
    check("all・not",
        Conditions.evaluate(
            object("{\"all\":[{\"field\":\"priority\",\"equals\":1},{\"not\":{\"field\":\"coolType\",\"equals\":\"frozen\"}}]}"), scope),
        true);
  }

  private static void references() {
    List<Map<String, Object>> rows = new ArrayList<>();
    for (int index = 1; index <= 25; index++) {
      rows.add(Map.of("amount", index * 100));
    }
    FormDefinition definition = definition("{\"mode\":\"fixedRows\",\"list\":\"lines\",\"rowsPerPage\":10}");
    List<RenderPage> pages =
        Paginator.paginate(definition, List.of(new FormData(Map.of("title", "x"), Map.of("lines", rows))), 0);
    RenderScope second = pages.get(1).scope();
    check("頁計", ValueResolver.resolve("$page.sum.amount", second), 15500.0);
    check("繰越", ValueResolver.resolve("$page.carriedSum.amount", second), 5500.0);
    check("一覧の行数", ValueResolver.resolve("$list.lines.count", second), 25);
    check("ページ番号", ValueResolver.resolve("$page.number", second), 2);
    check("文言", ValueResolver.resolve("$text.honorific", second), "様");
    check("見出しの文言", ValueResolver.resolveLabel("$text.honorific", Map.of("honorific", "様")), "様");
  }

  private static void pagination() {
    FormDefinition fixedRows = definition("{\"mode\":\"fixedRows\",\"list\":\"lines\",\"rowsPerPage\":10}");
    check("行が0件でも1ページ",
        Paginator.paginate(fixedRows, List.of(new FormData(Map.of(), Map.of())), 0).size(), 1);
    FormDefinition sheet =
        definition("{\"mode\":\"labelSheet\",\"columns\":2,\"rows\":3,\"labelWidthMm\":90,\"labelHeightMm\":40,\"offsetXMm\":10,\"offsetYMm\":20}");
    List<FormData> records = new ArrayList<>();
    for (int index = 0; index < 7; index++) {
      records.add(new FormData(Map.of(), Map.of()));
    }
    List<RenderPage> pages = Paginator.paginate(sheet, records, 4);
    check("使用済みの面を飛ばした用紙の枚数", pages.size(), 2);
    check("1枚目のラベルの数", pages.get(0).labels().size(), 2);
    check("5面目の位置", pages.get(0).labels().get(0).xMm() + "," + pages.get(0).labels().get(0).yMm(), "10.0,100.0");
  }

  private static void barcodes() {
    check("Code 128", bars("code128", "TAG-001"), ReferencePatterns.CODE128);
    check("Code 39", bars("code39", "TAG-001"), ReferencePatterns.CODE39);
    check("EAN-13", bars("ean13", "4901234567894"), ReferencePatterns.EAN13);
    check("EAN-13（12桁）", bars("ean13", "490123456789"), ReferencePatterns.EAN13);
    check("NW-7", bars("codabar", "A412688035172A"), ReferencePatterns.CODABAR);
    check("GS1-128", bars("gs1-128", "(01)09501101530003(17)261231(10)LOT-A1"), ReferencePatterns.GS1_128);
    check("QR コード", matrix("qrcode", "TAG-261204-017"), ReferencePatterns.QR);
    check("DataMatrix", matrix("datamatrix", "ABC123"), ReferencePatterns.DATA_MATRIX);
    checkRejected("EAN-13 のチェックディジット", "ean13", "4901234567890");
    check("QR コード（数字・英数字・バイトの混在）", pattern("qrcode", "PO#4500012345/ITEM:00010/QTY:120"), ReferencePatterns.QR_MIXED);
    check("DataMatrix（日本語は Base256）", pattern("datamatrix", "納品書 No.12345"), ReferencePatterns.DATA_MATRIX_BASE256);
    check("DataMatrix（英大文字は C40）", pattern("datamatrix", "DB+VGUGO"), ReferencePatterns.DATA_MATRIX_C40);
    check("GS1 DataMatrix", pattern("gs1-datamatrix", "(01)04912345678904(17)271231(10)LOT1"), ReferencePatterns.GS1_DATA_MATRIX);
    check("PDF417", pattern("pdf417", "PL-2026-001234"), ReferencePatterns.PDF417);
    check("ITF-14", pattern("itf14", "14912345678901"), ReferencePatterns.ITF14);
    check("EAN-8", pattern("ean8", "4901234"), ReferencePatterns.EAN8);
    check("UPC-A", pattern("upca", "01234567890"), ReferencePatterns.UPCA);
    check("カスタマバーコード", pattern("japanpost", "1050011-3-2-1"), ReferencePatterns.JAPAN_POST);
    checkRejected("ITF-14 の桁数", "itf14", "12345");
    checkRejected("NW-7 のスタート文字", "codabar", "123456");
    checkRejected("GS1-128 の桁数", "gs1-128", "(01)123");
    checkRejected("Code 39 の小文字", "code39", "abc");
  }

  /** 複写式：1件を部の数だけ描き、部ごとに $copy.* が決まる。 */
  private static void copies() {
    FormDefinition definition =
        new FormDefinition(
            object(
                "{\"id\":\"check\",\"version\":1,\"title\":\"確認\","
                    + "\"paper\":{\"widthMm\":210,\"heightMm\":297,\"marginMm\":0},"
                    + "\"pagination\":{\"mode\":\"single\"},"
                    + "\"copies\":[{\"id\":\"a\",\"label\":\"納品書\"},{\"id\":\"b\",\"label\":\"受領書\"}],"
                    + "\"body\":{\"type\":\"box\",\"children\":[]}}"));
    List<FormData> records = FormData.listFromJson("[{\"values\":{}},{\"values\":{}}]");
    List<RenderPage> pages = Paginator.paginate(definition, records, 0);
    check("複写式のページ数（2件×2部）", pages.size(), 4);
    check("2ページ目の部の名前", ValueResolver.resolve("$copy.label", pages.get(1).scope()), "受領書");
    check("3ページ目は2件目の1部目", ValueResolver.resolve("$copy.number", pages.get(2).scope()) + "/"
        + ValueResolver.resolve("$record.number", pages.get(2).scope()), "1/2");
  }

  /** 検証：帳票定義の形式の規則で問題を見つけ、決まったコードで知らせる。 */
  private static void validation() {
    FormDefinition definition =
        new FormDefinition(
            object(
                "{\"formatVersion\":1,\"id\":\"check\",\"version\":1,\"title\":\"確認\","
                    + "\"paper\":{\"widthMm\":210,\"heightMm\":297,\"marginMm\":10},"
                    + "\"pagination\":{\"mode\":\"single\"},\"inputs\":{},"
                    + "\"background\":{\"src\":\"images/base.svg\"},"
                    + "\"body\":{\"type\":\"box\",\"children\":["
                    + "{\"type\":\"text\",\"field\":\"$copy.label\",\"xMm\":0,\"yMm\":0,\"widthMm\":50,\"heightMm\":10},"
                    + "{\"type\":\"text\",\"text\":\"縦\",\"writingMode\":\"vertical\",\"cells\":{\"count\":3},"
                    + "\"xMm\":0,\"yMm\":20,\"widthMm\":10,\"heightMm\":30}]}}"));
    List<String> codes =
        dev.paperloom.pdf.validation.PaperloomValidator.validateDefinition(definition).stream()
            .map(issue -> issue.code())
            .sorted()
            .toList();
    check(
        "検証のコード",
        codes,
        List.of("layout.background_margin", "layout.vertical_text_cells", "reference.copy_value_not_available"));
  }

  /** WebP：可逆（透明あり）と非可逆を読む。値は libwebp（Pillow）で読んだものと同じ。 */
  private static void webp() throws java.io.IOException {
    java.util.Base64.Decoder base64 = java.util.Base64.getDecoder();
    java.awt.image.BufferedImage lossless =
        dev.paperloom.pdf.image.WebpDecoder.decode(
            base64.decode(
                "UklGRkQAAABXRUJQVlA4TDcAAAAvBcAAEB8gEEhxeGMtECB48L9KIJCksz/gAoKi65YLYO+qoKCRpOZ7Bz+YwBwWERXR/zh59+MvAA=="));
    check("WebP（可逆）の大きさ", lossless.getWidth() + "x" + lossless.getHeight(), "6x4");
    check("WebP（可逆）の色", Integer.toHexString(lossless.getRGB(1, 0)), "ff0080ff");
    check("WebP（可逆）の半透明", Integer.toHexString(lossless.getRGB(2, 0)), "8014c828");
    java.awt.image.BufferedImage lossy =
        dev.paperloom.pdf.image.WebpDecoder.decode(
            base64.decode(
                "UklGRj4AAABXRUJQVlA4IDIAAADQAQCdASoQABAAAMASJaACdLoB+AADsAD+98Rf/0Yfww/hh/jB//aln7Us/aln/aYgAA=="));
    check("WebP（非可逆）の色", Integer.toHexString(lossy.getRGB(8, 8) & 0xFFFFFF), "c72825");
  }

  private static void rendering(Path fonts, Path samples) throws Exception {
    PaperloomPdf renderer =
        PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assetDirectory(samples).build();
    FormDefinition definition = DefinitionLoader.load(samples.resolve("definitions/item-label-v2.json"));
    List<FormData> records = FormData.listFromFile(samples.resolve("data/item-label-batch.json"));
    byte[] pdf = renderer.render(definition, records);
    try (PDDocument document = Loader.loadPDF(pdf)) {
      check("現品票のページ数", document.getNumberOfPages(), records.size());
      String text = new PDFTextStripper().getText(document);
      check("現品票の文字", text.contains("TAG-261204-017") && text.contains("1,250 個"), true);
    }
    FormDefinition variant = DefinitionLoader.load(samples.resolve("definitions/format-demo-b-v1.json"));
    check("派生定義の書式", variant.formats().containsKey("date"), true);
    Path output = Files.createTempFile("paperloom-check", ".pdf");
    Files.write(output, pdf);
    System.out.println("確認用の PDF: " + output);
  }

  /** 複数の帳票・分割・PDF/A・暗号化・縦書き・flow・SVG の下地。 */
  private static void documents(Path fonts, Path samples) throws Exception {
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
      check("まとめた PDF のページ数", document.getNumberOfPages(), 1 + 3 + 2);
      check("まとめた PDF の題名", document.getDocumentInformation().getTitle(), "まとめて印刷");
      String text = new PDFTextStripper().getText(document);
      check("flow の帳票のページ番号は帳票ごと", text.contains("3 / 3") && !text.contains("6 / 6"), true);
    }

    List<byte[]> each = renderer.renderEach(certificate, certificateData, RenderOptions.DEFAULT);
    check("1件ずつの PDF の数", each.size(), certificateData.size());

    byte[] archived = renderer.render(estimate, estimateData, RenderOptions.builder().pdfA(true).author("経理部").build());
    try (PDDocument document = Loader.loadPDF(archived)) {
      String xmp = new String(document.getDocumentCatalog().getMetadata().toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
      check("PDF/A の印", xmp.contains("<pdfaid:part>2</pdfaid:part>") && xmp.contains("<pdfaid:conformance>B</pdfaid:conformance>"), true);
      check("PDF/A の作成者", xmp.contains("経理部") && "経理部".equals(document.getDocumentInformation().getAuthor()), true);
      check("PDF/A の出力インテント", document.getDocumentCatalog().getOutputIntents().size(), 1);
    }

    byte[] protectedPdf =
        renderer.render(
            estimate,
            estimateData,
            RenderOptions.builder()
                .protection(PdfProtection.builder().userPassword("1234").allowCopying(false).build())
                .build());
    try (PDDocument document = Loader.loadPDF(protectedPdf, "1234")) {
      check("暗号化", document.isEncrypted(), true);
      check("複製の禁止", document.getCurrentAccessPermission().canExtractContent(), false);
      check("印刷は許す", document.getCurrentAccessPermission().canPrint(), true);
    }
    try {
      RenderOptions.builder().pdfA(true).protection(PdfProtection.builder().build()).build();
      fail("PDF/A と暗号化を一緒に指定しても例外になりませんでした");
    } catch (IllegalStateException expected) {
      passed++;
    }

    try (PDDocument document = Loader.loadPDF(renderer.render(certificate, certificateData))) {
      String text = new PDFTextStripper().getText(document);
      check("縦書きの文字", text.contains("合") && text.contains("格"), true);
    }
    svgOnlyFont(fonts);
    tableInRow(fonts);
  }

  /** row の中の stack に置いた表を、途中で分けずに描く（図の横の工具の一覧など）。 */
  private static void tableInRow(Path fonts) throws Exception {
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
      check("row の中の表の行", text.contains("荒加工バイト") && text.contains("ノギス"), true);
      check("row の中の表の高さ（下の部品が重ならない）",
          text.indexOf("ノギス") >= 0 && text.indexOf("表の下") > text.indexOf("ノギス"), true);
    }
  }

  /** SVG の文字にだけ使った書体も、PDF に埋め込まれる（帳票の文字では使っていない明朝の太字）。 */
  private static void svgOnlyFont(Path fonts) throws Exception {
    byte[] svg =
        ("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 200 60\">"
                + "<text x=\"10\" y=\"38\" font-size=\"20\" font-weight=\"bold\" font-family=\"serif\">明朝の太字</text></svg>")
            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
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
      check("SVG の文字", new PDFTextStripper().getText(document).trim(), "明朝の太字");
      java.util.List<String> notEmbedded = new ArrayList<>();
      var xobjects = document.getPage(0).getResources();
      for (org.apache.pdfbox.cos.COSName name : xobjects.getXObjectNames()) {
        if (xobjects.getXObject(name) instanceof org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject form) {
          for (org.apache.pdfbox.cos.COSName fontName : form.getResources().getFontNames()) {
            var font = form.getResources().getFont(fontName);
            if (!font.isEmbedded()) {
              notEmbedded.add(font.getName());
            }
          }
        }
      }
      check("SVG の文字の書体を埋め込む", notEmbedded, List.of());
    }
  }

  private static String pattern(String symbology, String value) {
    Barcode barcode = Barcodes.encode(symbology, value, "M");
    return switch (barcode.kind()) {
      case FOUR_STATE -> barcode.statesAsText();
      case MATRIX, STACKED -> barcode.modulesAsText();
      default -> barcode.barsAsText();
    };
  }

  private static String format(Object value, String options) {
    return ValueFormatter.format(value, object(options), Map.of());
  }

  private static String bars(String symbology, String value) {
    return Barcodes.encode(symbology, value, "M").barsAsText();
  }

  private static String matrix(String symbology, String value) {
    Barcode barcode = Barcodes.encode(symbology, value, "M");
    StringBuilder text = new StringBuilder();
    for (boolean[] row : barcode.modules()) {
      for (boolean module : row) {
        text.append(module ? '1' : '0');
      }
    }
    return text.toString();
  }

  private static void checkRejected(String name, String symbology, String value) {
    try {
      Barcodes.encode(symbology, value, "M");
      fail(name + "：例外になりませんでした");
    } catch (BarcodeException expected) {
      passed++;
    }
  }

  private static RenderScope scope(Map<String, Object> values, List<Map<String, Object>> rows) {
    return new RenderScope(
        values,
        Map.of("lines", rows),
        Map.of("honorific", "様"),
        new RenderScope.RecordPosition(1, 1),
        new RenderScope.PageScope(1, 1, "lines", rows, 0),
        null);
  }

  private static FormDefinition definition(String pagination) {
    return new FormDefinition(
        object(
            "{\"id\":\"check\",\"version\":1,\"title\":\"確認\",\"texts\":{\"honorific\":\"様\"},"
                + "\"paper\":{\"widthMm\":210,\"heightMm\":297,\"marginMm\":0},\"pagination\":"
                + pagination
                + ",\"body\":{\"type\":\"box\",\"children\":[]}}"));
  }

  private static JsonObject object(String json) {
    return JsonObject.of(Json.parse(json));
  }

  private static void check(String name, Object actual, Object expected) {
    if (expected.equals(actual)) {
      passed++;
    } else {
      fail(name + "：期待 " + expected + "、実際 " + actual);
    }
  }

  private static void fail(String message) {
    failures.add(message);
  }
}
