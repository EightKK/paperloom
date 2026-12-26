package dev.paperloom.pdf;

import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.image.ImageStore;
import dev.paperloom.pdf.pagination.Paginator;
import dev.paperloom.pdf.text.FontSession;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.trace.TraceRecorder;
import dev.paperloom.pdf.validation.ComponentIds;
import dev.paperloom.pdf.validation.IssueSource;
import dev.paperloom.pdf.values.RenderScope;
import org.apache.pdfbox.pdmodel.PDDocument;

/**
 * {@link PageDrawer} が部品に渡す {@link DrawContext} を作る。部品が知らせた問題（{@link DrawContext#report}）には、
 * 描いている帳票・件・ページの番号を付けて {@link RenderIssues} に渡す。1つの PDF を作る間だけ使う。
 */
final class PageContexts {

  private final PDDocument document;
  private final FontSession session;
  private final ImageStore images;
  private final RenderIssues issues;
  private final TraceRecorder traces;
  /** いま描いている帳票が、PDF にまとめる帳票の何番目か（0 から）。 */
  private int jobIndex;

  PageContexts(PDDocument document, FontSession session, ImageStore images, RenderIssues issues, TraceRecorder traces) {
    this.document = document;
    this.session = session;
    this.images = images;
    this.issues = issues;
    this.traces = traces;
  }

  /** これから描く帳票が、PDF にまとめる帳票の何番目か（0 から）。 */
  void startJob(int jobIndex) {
    this.jobIndex = jobIndex;
  }

  /** ページに分けるだけ（描かない）ときの context。問題は描くときに知らせるので、ここでは受け取らない。 */
  DrawContext layout(FormDefinition definition, RenderScope scope) {
    return new DrawContext(
        null, session, images, scope, definition.formats(), definition.font(), rowsPerPage(definition), originOf(definition));
  }

  /**
   * PDF の最後のページ（いま描いているページ）に描く context。
   *
   * @param scope 描く件の値。問題には、この件の番号を付ける
   * @param slotIndex ラベル用紙の何番目の面か（0 から）。ラベル用紙の面でなければ null
   */
  DrawContext page(FormDefinition definition, RenderScope scope, Canvas canvas, Integer slotIndex) {
    int job = jobIndex;
    int recordIndex = scope.record().number() - 1;
    int pageNumber = document.getNumberOfPages();
    return new DrawContext(
        canvas,
        session,
        images,
        scope,
        definition.formats(),
        definition.font(),
        rowsPerPage(definition),
        originOf(definition),
        issue -> issues.report(IssueSource.addTo(ComponentIds.addTo(issue, definition.json().asMap()), definition.parts()), job, recordIndex, pageNumber))
        .withTrace(traces.page(scope, pageNumber, slotIndex));
  }

  /**
   * 描ける領域の左上の位置（用紙の端から。mm）。余白を px（1/96 インチ）の整数に丸めた位置に置き、
   * 文字のベースラインを px の整数にそろえる基準にする。
   */
  static double contentOriginMm(FormDefinition.Paper paper) {
    return Units.snapToPxMm(paper.marginMm());
  }

  private static int rowsPerPage(FormDefinition definition) {
    return Paginator.fixedTableRows(definition.pagination());
  }

  private static double originOf(FormDefinition definition) {
    return contentOriginMm(definition.paper());
  }
}
