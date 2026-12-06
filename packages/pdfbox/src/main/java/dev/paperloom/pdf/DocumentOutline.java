package dev.paperloom.pdf;

import dev.paperloom.pdf.values.ScalarValues;
import java.util.ArrayList;
import java.util.Arrays;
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

  /**
   * 帳票1つ分のしおり。印字データ1件ごとに、その件を最初に描いたページを指す。ページを1回だけたどって
   * 件ごとの最初のページを求める（件ごとに全ページを探すと、件数×ページ数の手間になる）。
   *
   * @param firstPage 帳票の最初のページの番号（0 から）
   * @param pageRecords 描いたページごとの、そのページに描いた印字データの番号（1 から。ラベル用紙では複数）
   */
  static FormMarks formMarks(FormJob job, int firstPage, List<List<Integer>> pageRecords, RenderOptions options) {
    int[] firstPageOf = new int[job.records().size() + 1];
    Arrays.fill(firstPageOf, -1);
    for (int index = 0; index < pageRecords.size(); index++) {
      for (int number : pageRecords.get(index)) {
        if (number >= 1 && number < firstPageOf.length && firstPageOf[number] < 0) {
          firstPageOf[number] = firstPage + index;
        }
      }
    }
    List<RecordMark> records = new ArrayList<>();
    for (int number = 1; number < firstPageOf.length; number++) {
      if (firstPageOf[number] >= 0) {
        records.add(new RecordMark(recordTitle(job, number, options), firstPageOf[number]));
      }
    }
    return new FormMarks(job.definition().title(), records);
  }

  /** しおりの、印字データ1件の題名。bookmarkField の値があればそれ、なければ「N 件目」。 */
  private static String recordTitle(FormJob job, int number, RenderOptions options) {
    Object value =
        options.bookmarkField() == null ? null : job.records().get(number - 1).values().get(options.bookmarkField());
    String text = ScalarValues.toStringOrEmpty(value);
    return text.isBlank() ? number + " 件目" : text;
  }

  /** しおりを文書に付ける。 */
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
