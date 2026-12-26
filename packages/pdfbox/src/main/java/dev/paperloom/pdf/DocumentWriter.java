package dev.paperloom.pdf;

import dev.paperloom.pdf.draw.image.ImageStore;
import dev.paperloom.pdf.text.FontLibrary;
import dev.paperloom.pdf.text.FontSession;
import dev.paperloom.pdf.trace.TraceRecorder;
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
 *
 * <p>描くときに見つけた問題は {@link RenderIssues} に集め、strict なら保存する前に止める（出力先には何も書かない）。
 */
final class DocumentWriter {

  private DocumentWriter() {}

  /**
   * 帳票を並べた順に描いた PDF を output に書き出す。output は閉じない。
   *
   * @param assets 画像（image 部品の src）を読む関数
   * @param title PDF の題名（RenderOptions に題名がないとき）
   * @param issues 描くときに見つけた問題を集める先
   * @throws RenderException strict で、描けない部品があったとき（output には何も書かない）
   */
  static void write(
      List<FormJob> jobs,
      FontLibrary fonts,
      Function<String, byte[]> assets,
      RenderOptions options,
      String title,
      RenderIssues issues,
      OutputStream output) {
    List<PDDocument> appendedSources = new ArrayList<>();
    try (PDDocument document = newDocument(options);
        FontSession session = new FontSession(fonts, document)) {
      TraceRecorder traces =
          TraceRecorder.of(options.renderTraceListener(), options.traceValues(), issues.recordOffset());
      List<DocumentOutline.FormMarks> marks = drawJobs(document, session, jobs, assets, options, issues, traces);
      issues.throwIfStrict(options);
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

  /**
   * 帳票を描いて問題を集めるだけで、書き出さない。strict の renderEach で、どの出力先も開く前に全件を確かめるときに使う。
   */
  static void check(
      List<FormJob> jobs, FontLibrary fonts, Function<String, byte[]> assets, RenderOptions options, RenderIssues issues) {
    try (PDDocument document = newDocument(options);
        FontSession session = new FontSession(fonts, document)) {
      // 記録は書き出すときに取る。ここでも取ると、同じ件の記録を2回渡すことになる。
      drawJobs(document, session, jobs, assets, options, issues, TraceRecorder.OFF);
    } catch (IOException error) {
      throw new UncheckedIOException("PDF を描けません", error);
    }
  }

  private static PDDocument newDocument(RenderOptions options) {
    return options.lowMemory() ? new PDDocument(IOUtils.createTempFileOnlyStreamCache()) : new PDDocument();
  }

  /** 帳票を並べた順に描く。@return しおりを付けるときの、帳票ごとの件の最初のページ（付けないときは空） */
  private static List<DocumentOutline.FormMarks> drawJobs(
      PDDocument document,
      FontSession session,
      List<FormJob> jobs,
      Function<String, byte[]> assets,
      RenderOptions options,
      RenderIssues issues,
      TraceRecorder traces)
      throws IOException {
    PageDrawer pages =
        new PageDrawer(document, session, new ImageStore(document, session, assets), options, issues, traces);
    List<DocumentOutline.FormMarks> marks = new ArrayList<>();
    for (int index = 0; index < jobs.size(); index++) {
      FormJob job = jobs.get(index);
      int firstPage = document.getNumberOfPages();
      List<List<Integer>> pageRecords = pages.drawJob(job, index);
      // しおりを付けないときは、件ごとの最初のページを求めない（大量の件数で無駄な計算をしない）。
      if (options.bookmarks()) {
        marks.add(DocumentOutline.formMarks(job, firstPage, pageRecords, options));
      }
    }
    return marks;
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
