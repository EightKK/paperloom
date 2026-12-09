package dev.paperloom.pdf;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.GregorianCalendar;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentCatalog;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.common.PDMetadata;
import org.apache.pdfbox.pdmodel.graphics.color.PDOutputIntent;

/**
 * 描き終えた PDF に、文書の情報（題名・作成日時など）、PDF/A の印、暗号化を加える。
 */
final class DocumentFinisher {

  static final String PRODUCER = "Paperloom PDF (Apache PDFBox)";
  private static final String SRGB = "sRGB IEC61966-2.1";

  private DocumentFinisher() {}

  static void finish(PDDocument document, RenderOptions options, String defaultTitle) throws IOException {
    // 文書の情報と XMP は同じ文字列でなければ PDF/A にならない。XML 1.0 に書けない文字は
    // 定義の title が JSON として正しければ入りうるので、両方に同じ除去を通した文字列を使う。
    String title = stripInvalidXmlChars(options.title() != null ? options.title() : defaultTitle);
    String author = options.author() != null ? stripInvalidXmlChars(options.author()) : null;
    OffsetDateTime now = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    PDDocumentInformation information = document.getDocumentInformation();
    information.setTitle(title);
    if (author != null) {
      information.setAuthor(author);
    }
    information.setProducer(PRODUCER);
    GregorianCalendar calendar = GregorianCalendar.from(now.toZonedDateTime());
    information.setCreationDate(calendar);
    information.setModificationDate(calendar);
    if (options.pdfA()) {
      markPdfA(document, title, author, now);
    }
    if (options.protection() != null) {
      document.protect(options.protection().toPolicy());
    }
  }

  /**
   * PDF/A-2b にする。文書の情報と同じ内容の XMP、sRGB の出力インテントを付ける。
   * 書体はすべて埋め込み済み、暗号化なし（RenderOptions で暗号化と一緒には指定できない）。
   */
  private static void markPdfA(PDDocument document, String title, String author, OffsetDateTime now)
      throws IOException {
    document.setVersion(1.7f);
    PDDocumentCatalog catalog = document.getDocumentCatalog();
    PDMetadata metadata = new PDMetadata(document);
    metadata.importXMPMetadata(xmp(title, author, now).getBytes(StandardCharsets.UTF_8));
    catalog.setMetadata(metadata);
    byte[] profile = ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData();
    PDOutputIntent intent = new PDOutputIntent(document, new ByteArrayInputStream(profile));
    intent.setInfo(SRGB);
    intent.setOutputCondition(SRGB);
    intent.setOutputConditionIdentifier(SRGB);
    intent.setRegistryName("http://www.color.org");
    catalog.addOutputIntent(intent);
  }

  private static String xmp(String title, String author, OffsetDateTime now) {
    String date = now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    StringBuilder xml = new StringBuilder();
    xml.append("<?xpacket begin=\"﻿\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n")
        .append("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">\n")
        .append(" <rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n")
        .append("  <rdf:Description rdf:about=\"\"\n")
        .append("    xmlns:dc=\"http://purl.org/dc/elements/1.1/\"\n")
        .append("    xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\"\n")
        .append("    xmlns:pdf=\"http://ns.adobe.com/pdf/1.3/\"\n")
        .append("    xmlns:pdfaid=\"http://www.aiim.org/pdfa/ns/id/\">\n")
        .append("   <dc:format>application/pdf</dc:format>\n")
        .append("   <dc:title><rdf:Alt><rdf:li xml:lang=\"x-default\">")
        .append(escape(title))
        .append("</rdf:li></rdf:Alt></dc:title>\n");
    if (author != null) {
      xml.append("   <dc:creator><rdf:Seq><rdf:li>").append(escape(author)).append("</rdf:li></rdf:Seq></dc:creator>\n");
    }
    xml.append("   <xmp:CreateDate>").append(date).append("</xmp:CreateDate>\n")
        .append("   <xmp:ModifyDate>").append(date).append("</xmp:ModifyDate>\n")
        .append("   <pdf:Producer>").append(PRODUCER).append("</pdf:Producer>\n")
        .append("   <pdfaid:part>2</pdfaid:part>\n")
        .append("   <pdfaid:conformance>B</pdfaid:conformance>\n")
        .append("  </rdf:Description>\n")
        .append(" </rdf:RDF>\n")
        .append("</x:xmpmeta>\n")
        .append("<?xpacket end=\"w\"?>");
    return xml.toString();
  }

  /**
   * XML 1.0 で許されない文字（制御文字、U+FFFE・U+FFFF、対にならないサロゲート）を取り除く。
   * 許されるのは タブ・改行・復帰、U+0020–U+D7FF、U+E000–U+FFFD、補助面の文字。
   */
  static String stripInvalidXmlChars(String text) {
    StringBuilder out = new StringBuilder(text.length());
    for (int i = 0; i < text.length(); ) {
      int cp = text.codePointAt(i);
      i += Character.charCount(cp);
      // 対にならないサロゲートは codePointAt がそのまま返し、0xD800–0xDFFF なので下で外れる。
      boolean valid =
          cp == 0x9 || cp == 0xA || cp == 0xD
              || (cp >= 0x20 && cp <= 0xD7FF)
              || (cp >= 0xE000 && cp <= 0xFFFD)
              || (cp >= 0x10000 && cp <= 0x10FFFF);
      if (valid) {
        out.appendCodePoint(cp);
      }
    }
    return out.toString();
  }

  private static String escape(String text) {
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
  }
}
