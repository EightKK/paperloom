package dev.paperloom.pdf;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.draw.Canvas;
import dev.paperloom.pdf.draw.ComponentDrawer;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.FlowDrawer;
import dev.paperloom.pdf.draw.ImageStore;
import dev.paperloom.pdf.draw.Rect;
import dev.paperloom.pdf.draw.SheetDecorations;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.pagination.LabelGrid;
import dev.paperloom.pdf.pagination.Paginator;
import dev.paperloom.pdf.pagination.RenderPage;
import dev.paperloom.pdf.text.FontSession;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.values.Conditions;
import dev.paperloom.pdf.values.RenderScope;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;

/**
 * 帳票のページを PDF に描く。1つの PDF を作る間だけ使う（書体と画像は、その PDF に読み込んだものを使う）。
 * 公開の入り口（検証・出力の指定・しおり）は {@link PaperloomPdf}、ページに分ける規則は {@link Paginator}。
 */
final class PageDrawer {

  private final PDDocument document;
  private final FontSession session;
  private final ImageStore images;
  private final RenderOptions options;

  PageDrawer(PDDocument document, FontSession session, ImageStore images, RenderOptions options) {
    this.document = document;
    this.session = session;
    this.images = images;
    this.options = options;
  }

  /**
   * 帳票1つ分のページを描く。
   *
   * @return 描いたページごとの、そのページに描いた印字データの番号（1 から。ラベル用紙では複数）
   */
  List<List<Integer>> drawJob(FormJob job) throws IOException {
    FormDefinition definition = job.definition();
    List<RenderPage> pages = Paginator.paginate(definition, job.records(), job.labelSkip());
    if ("flow".equals(definition.mode())) {
      return drawFlow(definition, pages).stream().map(scope -> List.of(scope.record().number())).toList();
    }
    List<List<Integer>> pageRecords = new ArrayList<>();
    for (RenderPage page : pages) {
      drawPage(definition, page);
      pageRecords.add(
          page.isLabelSheet()
              ? page.labels().stream().map(label -> label.scope().record().number()).toList()
              : List.of(page.scope().record().number()));
    }
    return pageRecords;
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
                double margin = contentOriginMm(paper);
                if (page.isLabelSheet()) {
                  LabelGrid grid = LabelGrid.of(definition.pagination());
                  for (RenderPage.RenderLabel label : page.labels()) {
                    Rect area = new Rect(margin + label.xMm(), margin + label.yMm(), grid.labelWidthMm(), grid.labelHeightMm());
                    drawBody(definition, label.scope(), area, canvas);
                  }
                } else {
                  Rect area = new Rect(margin, margin, paper.contentWidthMm(), paper.contentHeightMm());
                  drawBody(definition, page.scope(), area, canvas);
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
    double margin = contentOriginMm(paper);
    double areaWidthMm = Units.snapToPxMm(paper.widthMm()) - margin * 2;
    // 描ける領域がない用紙（検証では layout.out_of_bounds）を検証を止めて描いても、ページ分けが終わるよう下限を設ける。
    double areaHeightPx =
        Math.max(
            Math.round(Units.mmToPx(paper.heightMm())) - Math.round(Units.mmToPx(paper.marginMm())) * 2,
            FlowDrawer.MIN_PAGE_HEIGHT_PX);
    List<RenderScope> scopes = new ArrayList<>();
    List<FlowDrawer.Page> flowPages = new ArrayList<>();
    for (RenderPage record : records) {
      DrawContext layout = contextOf(definition, record.scope(), null);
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
            DrawContext context = contextOf(definition, scope, canvas);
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

  /** 用紙1枚のページを足して、中身を描く。 */
  private void addPage(FormDefinition.Paper paper, Consumer<Canvas> content) throws IOException {
    PDPage pdfPage = new PDPage(new PDRectangle((float) Units.mmToPt(paper.widthMm()), (float) Units.mmToPt(paper.heightMm())));
    document.addPage(pdfPage);
    try (PDPageContentStream stream = new PDPageContentStream(document, pdfPage)) {
      content.accept(new Canvas(stream, paper.heightMm()));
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
      return;
    }
    FormDefinition.Paper paper = definition.paper();
    DrawContext context = contextOf(definition, scope, canvas);
    SheetDecorations.background(background, new Rect(0, 0, paper.widthMm(), paper.heightMm()), context);
  }

  /** 帳票の本体（box）を、描ける領域（ラベルなら1枚分）に描く。はみ出しは切る。透かしは本体の上に重ねる。 */
  private void drawBody(FormDefinition definition, RenderScope scope, Rect area, Canvas canvas) {
    JsonObject body = definition.body();
    DrawContext context = contextOf(definition, scope, canvas);
    if (Conditions.isVisible(body, scope)) {
      canvas.save();
      canvas.clip(area);
      ComponentDrawer.draw(body, area, context);
      canvas.restore();
    }
    JsonObject watermark = definition.watermark();
    if (watermark != null) {
      SheetDecorations.watermark(watermark, area, context);
    }
  }

  /** @param canvas 描く先のページ。ページに分けるだけ（描かない）ときは null */
  private DrawContext contextOf(FormDefinition definition, RenderScope scope, Canvas canvas) {
    int rowsPerPage = Paginator.fixedTableRows(definition.pagination());
    double pixelOriginY = contentOriginMm(definition.paper());
    return new DrawContext(canvas, session, images, scope, definition.formats(), definition.font(), rowsPerPage, pixelOriginY);
  }

  /**
   * 描ける領域の左上の位置（用紙の端から。mm）。余白を px（1/96 インチ）の整数に丸めた位置に置き、
   * 文字のベースラインを px の整数にそろえる基準にする。
   */
  private static double contentOriginMm(FormDefinition.Paper paper) {
    return Units.snapToPxMm(paper.marginMm());
  }
}
