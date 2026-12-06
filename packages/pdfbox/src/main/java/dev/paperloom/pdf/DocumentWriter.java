package dev.paperloom.pdf;

import dev.paperloom.pdf.draw.ImageStore;
import dev.paperloom.pdf.text.FontLibrary;
import dev.paperloom.pdf.text.FontSession;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;

/**
 * 帳票（{@link FormJob}）の並びから1つの PDF の文書を作って書き出す。ページを描き（{@link PageDrawer}）、つなぐ PDF
 * （{@link PdfAppender}）としおり（{@link DocumentOutline}）を足し、文書の情報・PDF/A・暗号化（{@link DocumentFinisher}）
 * をそろえてから保存する。検証は呼ぶ側（{@link PaperloomPdf}）が済ませておく。
 */
final class DocumentWriter {

  private DocumentWriter() {}

  /**
   * 帳票を並べた順に描いた PDF を output に書き出す。output は閉じない。
   *
   * @param assets 画像（image 部品の src）を読む関数
   * @param title PDF の題名（RenderOptions に題名がないとき）
   */
  static void write(
      List<FormJob> jobs,
      FontLibrary fonts,
      Function<String, byte[]> assets,
      RenderOptions options,
      String title,
      OutputStream output) {
    List<PDDocument> appendedSources = new ArrayList<>();
    try (PDDocument document =
            options.lowMemory() ? new PDDocument(IOUtils.createTempFileOnlyStreamCache()) : new PDDocument();
        FontSession session = new FontSession(fonts, document)) {
      PageDrawer pages = new PageDrawer(document, session, new ImageStore(document, session, assets), options);
      List<DocumentOutline.FormMarks> marks = new ArrayList<>();
      for (FormJob job : jobs) {
        int firstPage = document.getNumberOfPages();
        List<List<Integer>> pageRecords = pages.drawJob(job);
        // しおりを付けないときは、件ごとの最初のページを求めない（大量の件数で無駄な計算をしない）。
        if (options.bookmarks()) {
          marks.add(DocumentOutline.formMarks(job, firstPage, pageRecords, options));
        }
      }
      List<DocumentOutline.AppendedMark> appended =
          PdfAppender.append(document, options.appendedPdfs(), appendedSources);
      if (options.bookmarks()) {
        DocumentOutline.add(document, marks, appended);
      }
      DocumentFinisher.finish(document, options, title);
      document.save(output);
    } catch (IOException error) {
      throw new UncheckedIOException("PDF を書き出せません", error);
    } finally {
      closeAll(appendedSources);
    }
  }

  private static void closeAll(List<PDDocument> documents) {
    for (PDDocument document : documents) {
      try {
        document.close();
      } catch (IOException error) {
        // 読み込んだだけの元の文書。閉じられなくても、書き出した PDF には影響しない。
      }
    }
  }
}
