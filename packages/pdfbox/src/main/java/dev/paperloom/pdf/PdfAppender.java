package dev.paperloom.pdf;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;

/**
 * 帳票の後ろに、ほかの PDF（約款・図面など）のページをつなぐ。
 * つないだページは元の文書の中身を参照するので、元の文書は PDF を書き終えるまで閉じない（呼び出し側が閉じる）。
 */
final class PdfAppender {

  private PdfAppender() {}

  /**
   * @param sources 読み込んだ元の文書を入れる一覧。PDF を書き終えたら閉じる
   * @return つないだ PDF ごとのしおり（最初のページの番号）
   * @throws IllegalArgumentException PDF として読めない・パスワードが付いているとき
   */
  static List<DocumentOutline.AppendedMark> append(
      PDDocument document, List<RenderOptions.AppendedPdf> pdfs, List<PDDocument> sources) throws IOException {
    List<DocumentOutline.AppendedMark> marks = new ArrayList<>();
    for (RenderOptions.AppendedPdf pdf : pdfs) {
      PDDocument source = load(pdf);
      sources.add(source);
      int first = document.getNumberOfPages();
      for (PDPage page : source.getPages()) {
        // importPage は用紙の大きさと向きは親（ページの木）から引き継ぐが、リソース（画像・書体）は引き継がない。
        // 親に置いたリソースを使うページが白紙にならないよう、先にページ自身に持たせてからつなぐ
        // （source はここで読み込んだ写しなので、書き換えても呼び出し側の PDF は変わらない）。
        page.setResources(page.getResources());
        document.importPage(page);
      }
      // ページのない PDF には、しおりの行き先がない。
      if (document.getNumberOfPages() > first) {
        marks.add(new DocumentOutline.AppendedMark(pdf.title(), first));
      }
    }
    return marks;
  }

  /**
   * どの PDF もつなげるかを確かめる。何件ものファイルに書き出す前に使う。
   *
   * @throws IllegalArgumentException PDF として読めない・パスワードが付いているとき
   */
  static void check(List<RenderOptions.AppendedPdf> pdfs) throws IOException {
    for (RenderOptions.AppendedPdf pdf : pdfs) {
      load(pdf).close();
    }
  }

  private static PDDocument load(RenderOptions.AppendedPdf pdf) throws IOException {
    try {
      return Loader.loadPDF(pdf.pdf());
    } catch (InvalidPasswordException error) {
      throw new IllegalArgumentException("つなぐ PDF「" + pdf.title() + "」にパスワードが付いています", error);
    } catch (IOException error) {
      throw new IllegalArgumentException("つなぐ PDF「" + pdf.title() + "」を PDF として読めません", error);
    }
  }
}
