package dev.paperloom.pdf;

import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;

/**
 * PDF のしおり（目次）。印字データ1件ごとに、その最初のページへのしおりを作る。
 * 複数の帳票をまとめた PDF では、帳票ごとのしおりの下に並べる。つないだ PDF（約款など）にもしおりを付ける。
 */
final class DocumentOutline {

  private DocumentOutline() {}

  /**
   * 印字データ1件のしおり。
   *
   * @param page 最初のページの番号（0 から）
   */
  record RecordMark(String title, int page) {}

  /** 帳票1つ分のしおり。 */
  record FormMarks(String title, List<RecordMark> records) {}

  /**
   * つないだ PDF のしおり。
   *
   * @param page 最初のページの番号（0 から）
   */
  record AppendedMark(String title, int page) {}

  static void add(PDDocument document, List<FormMarks> forms, List<AppendedMark> appended) {
    PDDocumentOutline outline = new PDDocumentOutline();
    // 帳票が1つなら、件ごとのしおりを最上位に並べる（帳票の名前の一段を挟まない）。
    boolean grouped = forms.size() > 1;
    for (FormMarks form : forms) {
      if (form.records().isEmpty()) {
        continue;
      }
      if (!grouped) {
        form.records().forEach(mark -> outline.addLast(item(document, mark.title(), mark.page())));
        continue;
      }
      PDOutlineItem parent = item(document, form.title(), form.records().get(0).page());
      form.records().forEach(mark -> parent.addLast(item(document, mark.title(), mark.page())));
      outline.addLast(parent);
    }
    appended.forEach(mark -> outline.addLast(item(document, mark.title(), mark.page())));
    outline.openNode();
    document.getDocumentCatalog().setDocumentOutline(outline);
  }

  private static PDOutlineItem item(PDDocument document, String title, int page) {
    PDPageFitDestination destination = new PDPageFitDestination();
    destination.setPage(document.getPage(page));
    PDOutlineItem item = new PDOutlineItem();
    item.setTitle(title);
    item.setDestination(destination);
    return item;
  }
}
