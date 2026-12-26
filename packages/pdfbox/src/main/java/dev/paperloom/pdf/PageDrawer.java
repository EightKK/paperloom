package dev.paperloom.pdf;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.draw.ComponentDrawer;
import dev.paperloom.pdf.draw.ComponentPaths;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.PageBounds;
import dev.paperloom.pdf.draw.SheetDecorations;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.image.ImageStore;
import dev.paperloom.pdf.draw.layout.FlowDrawer;
import dev.paperloom.pdf.draw.layout.FlowLayout;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.pagination.LabelGrid;
import dev.paperloom.pdf.pagination.Paginator;
import dev.paperloom.pdf.pagination.RenderPage;
import dev.paperloom.pdf.text.FontSession;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.trace.TraceEntry;
import dev.paperloom.pdf.trace.TracePageBreak;
import dev.paperloom.pdf.trace.TraceRecorder;
import dev.paperloom.pdf.values.Conditions;
import dev.paperloom.pdf.values.RenderScope;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;

/**
 * 帳票のページを PDF に描く。1つの PDF を作る間だけ使う（書体と画像は、その PDF に読み込んだものを使う）。
 * 公開の入り口（検証・出力の指定・しおり）は {@link PaperloomPdf}、ページに分ける規則は {@link Paginator}、
 * 部品に渡す context と問題の知らせ先は {@link PageContexts}。
 */
final class PageDrawer {

  private final PDDocument document;
  private final RenderOptions options;
  private final PageContexts contexts;
  private final TraceRecorder traces;

  /**
   * @param issues 部品が知らせた問題を集める先
   * @param traces 描いたものを記録する先
   */
  PageDrawer(
      PDDocument document,
      FontSession session,
      ImageStore images,
      RenderOptions options,
      RenderIssues issues,
      TraceRecorder traces) {
    this.document = document;
    this.options = options;
    this.contexts = new PageContexts(document, session, images, issues, traces);
    this.traces = traces;
  }

  /**
   * 帳票1つ分のページを描く。
   *
   * @param jobIndex PDF にまとめる帳票の何番目か（0 から。問題を知らせるときに付ける）
   * @return 描いたページごとの、そのページに描いた印字データの番号（1 から。ラベル用紙では複数）
   */
  List<List<Integer>> drawJob(FormJob job, int jobIndex) throws IOException {
    contexts.startJob(jobIndex);
    int pagesBefore = document.getNumberOfPages();
    List<List<Integer>> pageRecords = drawPages(job);
    traces.finishJob(job.definition(), jobIndex, document.getNumberOfPages() - pagesBefore);
    return pageRecords;
  }

  private List<List<Integer>> drawPages(FormJob job) throws IOException {
    FormDefinition definition = job.definition();
    List<RenderPage> pages = Paginator.paginate(definition, job.records(), job.labelSkip());
    if ("flow".equals(definition.mode())) {
      return drawFlow(definition, pages).stream().map(scope -> List.of(scope.record().number())).toList();
    }
    List<List<Integer>> pageRecords = new ArrayList<>();
    RenderPage previous = null;
    for (RenderPage page : pages) {
      drawPage(definition, page);
      if (previous != null) {
        traces.pageBreak(page.scope(), document.getNumberOfPages(), breakReason(previous, page), null, null);
      }
      previous = page;
      pageRecords.add(
          page.isLabelSheet()
              ? page.labels().stream().map(label -> label.scope().record().number()).toList()
              : List.of(page.scope().record().number()));
    }
    return pageRecords;
  }

  /** 件・部・行の数・ラベル用紙の面で決まる改ページの理由。 */
  private static TracePageBreak.Reason breakReason(RenderPage previous, RenderPage page) {
    if (page.isLabelSheet()) {
      return TracePageBreak.Reason.SHEET_FULL;
    }
    boolean isSameBody =
        previous.scope().record().equals(page.scope().record())
            && Objects.equals(previous.scope().copy(), page.scope().copy());
    return isSameBody ? TracePageBreak.Reason.ROWS_PER_PAGE : newBodyReason(page.scope(), previous.scope());
  }

  /** 本体を新しく描き始めるページの、改ページの理由（次の件か、同じ件の次の部）。 */
  private static TracePageBreak.Reason newBodyReason(RenderScope scope, RenderScope previous) {
    return previous.record().equals(scope.record()) ? TracePageBreak.Reason.COPY : TracePageBreak.Reason.RECORD;
  }

  /** ページの大きさが決まっている帳票（single・fixedRows・labelSheet）の1ページ（ラベル用紙では1枚）。 */
  private void drawPage(FormDefinition definition, RenderPage page) throws IOException {
    FormDefinition.Paper paper = definition.paper();
    addPage(
        paper,
        canvas -> {
          drawBackground(definition, page.scope(), canvas);
          withPrintOffset(
              canvas,
              () -> {
                double margin = PageContexts.contentOriginMm(paper);
                Rect physicalPage = new Rect(-options.printOffsetXMm(), -options.printOffsetYMm(),
                    paper.widthMm(), paper.heightMm());
                if (page.isLabelSheet()) {
                  LabelGrid grid = LabelGrid.of(definition.pagination());
                  for (RenderPage.RenderLabel label : page.labels()) {
                    Rect area = new Rect(margin + label.xMm(), margin + label.yMm(), grid.labelWidthMm(), grid.labelHeightMm());
                    drawBody(definition, label.scope(), new PageBounds(area, true, physicalPage), canvas, label.slotIndex());
                  }
                } else {
                  Rect area = new Rect(margin, margin, paper.contentWidthMm(), paper.contentHeightMm());
                  drawBody(definition, page.scope(), new PageBounds(area, false, physicalPage), canvas, null);
                }
              });
        });
  }

  /**
   * flow の帳票。1件（複写式なら1部）ずつ本体をページに分け、総ページ数が決まってから描く。
   * ページ番号は、その帳票の全ページを通して数える。
   *
   * @return 描いたページごとの、そのページの印字データの scope
   */
  private List<RenderScope> drawFlow(FormDefinition definition, List<RenderPage> records) throws IOException {
    FormDefinition.Paper paper = definition.paper();
    double margin = PageContexts.contentOriginMm(paper);
    double areaWidthMm = Units.snapToPxMm(paper.widthMm()) - margin * 2;
    // 描ける領域がない用紙（検証では layout.out_of_bounds）を検証を止めて描いても、ページ分けが終わるよう下限を設ける。
    double areaHeightPx =
        Math.max(
            Math.round(Units.mmToPx(paper.heightMm())) - Math.round(Units.mmToPx(paper.marginMm())) * 2,
            FlowDrawer.MIN_PAGE_HEIGHT_PX);
    List<RenderScope> scopes = new ArrayList<>();
    List<FlowDrawer.Page> flowPages = new ArrayList<>();
    for (RenderPage record : records) {
      DrawContext layout = contexts.layout(definition, record.scope());
      for (FlowDrawer.Page page : FlowDrawer.paginate(definition.body(), areaWidthMm, areaHeightPx, layout)) {
        scopes.add(record.scope());
        flowPages.add(page);
      }
    }
    JsonObject pageNumber = definition.pagination().has("pageNumber") ? definition.pagination().object("pageNumber") : null;
    Rect area = new Rect(margin, margin, areaWidthMm, Units.pxToMm(areaHeightPx));
    for (int index = 0; index < flowPages.size(); index++) {
      FlowDrawer.Page page = flowPages.get(index);
      RenderScope scope = scopes.get(index);
      int number = index + 1;
      addPage(
          paper,
          canvas -> {
            DrawContext context = contexts.page(definition, scope, canvas, null);
            if (number > 1) {
              traceFlowBreak(page, scope, scopes.get(number - 2));
            }
            withPrintOffset(
                canvas,
                () -> {
                  FlowDrawer.draw(page, area, context);
                  if (pageNumber != null) {
                    FlowDrawer.drawPageNumber(
                        pageNumber, number, flowPages.size(), paper.widthMm(), paper.heightMm(), paper.marginMm(), context);
                  }
                });
          });
    }
    return scopes;
  }

  /** flow の帳票の改ページを記録する。1件（1部）の最初のページは、次の件か次の部へ移ったもの。 */
  private void traceFlowBreak(FlowDrawer.Page page, RenderScope scope, RenderScope previous) {
    FlowLayout.Break cause = page.cause();
    TracePageBreak.Reason reason = cause == null ? newBodyReason(scope, previous) : cause.reason();
    traces.pageBreak(
        scope,
        document.getNumberOfPages(),
        reason,
        cause == null ? null : cause.path(),
        cause == null ? null : cause.rowIndex());
  }

  /** 用紙1枚のページを足して、中身を描く。 */
  private void addPage(FormDefinition.Paper paper, Consumer<Canvas> content) throws IOException {
    PDPage pdfPage = new PDPage(new PDRectangle((float) Units.mmToPt(paper.widthMm()), (float) Units.mmToPt(paper.heightMm())));
    document.addPage(pdfPage);
    try (PDPageContentStream stream = new PDPageContentStream(document, pdfPage)) {
      Canvas canvas = new Canvas(stream, paper.heightMm());
      if (options.labelPrinterDpi() > 0) {
        canvas.alignToDots(LabelPrinterData.dotsPerInch(options.labelPrinterDpi()) / Units.MM_PER_INCH);
      }
      content.accept(canvas);
    }
  }

  /** 印字位置の補正（printOffsetMm）だけずらして描く。下地は用紙に印刷済みのものを表すので、この外で描く（動かさない）。 */
  private void withPrintOffset(Canvas canvas, Runnable content) {
    canvas.save();
    canvas.translate(options.printOffsetXMm(), options.printOffsetYMm());
    content.run();
    canvas.restore();
  }

  /** 下地を用紙全体に描く。印刷しない下地（print: false）は、previewBackground のときだけ描く。 */
  private void drawBackground(FormDefinition definition, RenderScope scope, Canvas canvas) {
    JsonObject background = definition.background();
    if (background == null || (!background.bool("print", Defaults.BACKGROUND_PRINT) && !options.previewBackground())) {
      if (background != null) {
        contexts
            .page(definition, scope, canvas, null)
            .trace()
            .hiddenPart("background", ComponentPaths.BACKGROUND, background, TraceEntry.HiddenReason.NOT_PRINTED);
      }
      return;
    }
    FormDefinition.Paper paper = definition.paper();
    DrawContext context = contexts.page(definition, scope, canvas, null);
    SheetDecorations.background(background, new Rect(0, 0, paper.widthMm(), paper.heightMm()), context);
  }

  /**
   * 帳票の本体（box）を、描ける領域（ラベルなら1枚分）に描く。はみ出しは切り、はみ出した部品を知らせる
   * （render.page_overflow）。透かしは本体の上に重ねる。
   *
   * @param bounds 描ける領域（ラベルなら1枚分）
   * @param slotIndex ラベル用紙の何番目の面か（0 から）。ラベル用紙でなければ null
   */
  private void drawBody(
      FormDefinition definition, RenderScope scope, PageBounds bounds, Canvas canvas, Integer slotIndex) {
    JsonObject body = definition.body();
    Rect area = bounds.area();
    DrawContext context = contexts.page(definition, scope, canvas, slotIndex);
    if (Conditions.isVisible(body, scope)) {
      DrawContext bodyContext = context.withPageBounds(bounds);
      canvas.save();
      canvas.clip(area);
      ComponentDrawer.draw(body, ComponentPaths.BODY, area, bodyContext);
      canvas.restore();
      bounds.report(bodyContext);
    } else {
      context.trace().hidden(body, ComponentPaths.BODY);
    }
    JsonObject watermark = definition.watermark();
    if (watermark != null) {
      SheetDecorations.watermark(watermark, area, context);
    }
  }
}
