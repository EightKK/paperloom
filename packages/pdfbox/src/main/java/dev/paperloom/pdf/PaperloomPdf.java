package dev.paperloom.pdf;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.definition.FormData;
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
import dev.paperloom.pdf.text.FontLibrary;
import dev.paperloom.pdf.text.FontSession;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.values.Conditions;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.PaperloomValidator;
import dev.paperloom.pdf.validation.ValidationException;
import dev.paperloom.pdf.values.RenderScope;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;

/**
 * 帳票定義と印字データから PDF を作る。
 *
 * <pre>{@code
 * PaperloomPdf renderer = PaperloomPdf.builder()
 *     .fonts(FontLibrary.fromDirectory(Path.of("fonts")))
 *     .assetDirectory(Path.of("forms"))
 *     .build();
 * byte[] pdf = renderer.render(DefinitionLoader.load(definitionFile), FormData.listFromFile(dataFile));
 * }</pre>
 *
 * <p>1つのインスタンスを複数のスレッドから同時に使ってよい（PDF ごとに書体や画像を読み込む）。
 */
public final class PaperloomPdf {

  private final FontLibrary fonts;
  private final Function<String, byte[]> assets;
  private final boolean validates;

  private PaperloomPdf(FontLibrary fonts, Function<String, byte[]> assets, boolean validates) {
    this.fonts = fonts;
    this.assets = assets;
    this.validates = validates;
  }

  public static Builder builder() {
    return new Builder();
  }

  /** PDF を作り、バイト列で返す。 */
  public byte[] render(FormDefinition definition, List<FormData> records) {
    return render(definition, records, RenderOptions.DEFAULT);
  }

  public byte[] render(FormDefinition definition, List<FormData> records, RenderOptions options) {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    render(definition, records, options, output);
    return output.toByteArray();
  }

  /**
   * 帳票定義と印字データを、帳票定義の形式（formatVersion 1）の規則で検証する。
   * 帳票定義にエラーがあれば、印字データは確かめずに帳票定義の問題だけを返す。
   */
  public List<Issue> validate(FormDefinition definition, List<FormData> records) {
    List<Issue> issues = PaperloomValidator.validateDefinition(definition);
    if (PaperloomValidator.hasErrors(issues)) {
      return issues;
    }
    List<Issue> all = new ArrayList<>(issues);
    all.addAll(PaperloomValidator.validateRecords(definition, records));
    return all;
  }

  /**
   * PDF を作り、output に書き出す。output は閉じない。
   *
   * @throws ValidationException 帳票定義か印字データにエラーがあるとき（検証を止めていなければ）
   */
  public void render(
      FormDefinition definition, List<FormData> records, RenderOptions options, OutputStream output) {
    validateOrThrow(definition, records);
    write(List.of(new FormJob(definition, records, options.labelSkip())), options, definition.title(), output);
  }

  /**
   * 複数の帳票（種類が違ってもよい）を1つの PDF にまとめる。並べた順にページが続く。
   * flow の帳票のページ番号は、帳票ごとに 1 から数える。RenderOptions の labelSkip は使わず、
   * 帳票ごとの {@link FormJob#labelSkip()} を使う。題名を指定しなければ、最初の帳票の title にする。
   *
   * @throws ValidationException どれかの帳票定義か印字データにエラーがあるとき（検証を止めていなければ）
   */
  public byte[] renderAll(List<FormJob> jobs, RenderOptions options) {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    renderAll(jobs, options, output);
    return output.toByteArray();
  }

  /** {@link #renderAll(List, RenderOptions)} の結果を output に書き出す。output は閉じない。 */
  public void renderAll(List<FormJob> jobs, RenderOptions options, OutputStream output) {
    if (jobs.isEmpty()) {
      throw new IllegalArgumentException("帳票を1つ以上指定してください");
    }
    for (FormJob job : jobs) {
      validateOrThrow(job.definition(), job.records());
    }
    write(jobs, options, jobs.get(0).definition().title(), output);
  }

  /**
   * 印字データを recordsPerFile 件ずつ別の PDF にする（取引先ごとの請求書をメールで送るとき、
   * 大量の伝票をいくつかのファイルに分けるときなど）。検証は最初に全件をまとめて行う。
   * labelSheet の帳票では、labelSkip は最初の PDF にだけ使う。
   *
   * @param sink 分けた PDF ごとに書き出し先を開く関数。開いた出力先は書き終えたら閉じる
   * @throws ValidationException 帳票定義か印字データにエラーがあるとき（検証を止めていなければ）
   */
  public void renderEach(
      FormDefinition definition, List<FormData> records, int recordsPerFile, RenderOptions options, PdfSink sink) {
    if (recordsPerFile < 1) {
      throw new IllegalArgumentException("recordsPerFile は 1 以上にしてください");
    }
    validateOrThrow(definition, records);
    for (int start = 0, file = 0; start < records.size(); start += recordsPerFile, file++) {
      List<FormData> chunk = records.subList(start, Math.min(records.size(), start + recordsPerFile));
      int skip = file == 0 ? options.labelSkip() : 0;
      try (OutputStream output = sink.open(file, chunk)) {
        write(List.of(new FormJob(definition, chunk, skip)), options, definition.title(), output);
      } catch (IOException error) {
        throw new UncheckedIOException("PDF を書き出せません", error);
      }
    }
  }

  /** 印字データ1件ごとに別の PDF を作り、バイト列を印字データと同じ順に返す。 */
  public List<byte[]> renderEach(FormDefinition definition, List<FormData> records, RenderOptions options) {
    List<ByteArrayOutputStream> outputs = new ArrayList<>();
    renderEach(
        definition,
        records,
        1,
        options,
        (index, chunk) -> {
          ByteArrayOutputStream output = new ByteArrayOutputStream();
          outputs.add(output);
          return output;
        });
    return outputs.stream().map(ByteArrayOutputStream::toByteArray).toList();
  }

  private void validateOrThrow(FormDefinition definition, List<FormData> records) {
    if (validates) {
      List<Issue> issues = validate(definition, records);
      if (PaperloomValidator.hasErrors(issues)) {
        // 形の誤った定義では id が文字列とは限らないので、id() で読まずにそのまま文字にする。
        throw new ValidationException("帳票定義「" + definition.json().raw("id") + "」か印字データ", issues);
      }
    }
  }

  private void write(List<FormJob> jobs, RenderOptions options, String title, OutputStream output) {
    List<PDDocument> appendedSources = new ArrayList<>();
    try (PDDocument document =
            options.lowMemory() ? new PDDocument(IOUtils.createTempFileOnlyStreamCache()) : new PDDocument();
        FontSession session = new FontSession(fonts, document)) {
      ImageStore images = new ImageStore(document, session, assets);
      List<DocumentOutline.FormMarks> marks = new ArrayList<>();
      for (FormJob job : jobs) {
        int firstPage = document.getNumberOfPages();
        List<List<Integer>> pageRecords = drawJob(job, options, document, session, images);
        // しおりを付けないときは、件ごとの最初のページを求めない（大量の件数で無駄な計算をしない）。
        if (options.bookmarks()) {
          marks.add(formMarks(job, firstPage, pageRecords, options));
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

  /**
   * 帳票1つ分のページを描く。
   *
   * @return 描いたページごとの、そのページに描いた印字データの番号（1 から。ラベル用紙では複数）
   */
  private static List<List<Integer>> drawJob(
      FormJob job, RenderOptions options, PDDocument document, FontSession session, ImageStore images)
      throws IOException {
    FormDefinition definition = job.definition();
    List<RenderPage> pages = Paginator.paginate(definition, job.records(), job.labelSkip());
    if ("flow".equals(definition.mode())) {
      return drawFlow(definition, pages, options, document, session, images).stream()
          .map(scope -> List.of(scope.record().number()))
          .toList();
    }
    List<List<Integer>> pageRecords = new ArrayList<>();
    for (RenderPage page : pages) {
      drawPage(definition, page, options, document, session, images);
      pageRecords.add(
          page.isLabelSheet()
              ? page.labels().stream().map(label -> label.scope().record().number()).toList()
              : List.of(page.scope().record().number()));
    }
    return pageRecords;
  }

  /**
   * 帳票1つ分のしおり。印字データ1件ごとに、その件を最初に描いたページを指す。ページを1回だけたどって
   * 件ごとの最初のページを求める（件ごとに全ページを探すと、件数×ページ数の手間になる）。
   */
  static DocumentOutline.FormMarks formMarks(
      FormJob job, int firstPage, List<List<Integer>> pageRecords, RenderOptions options) {
    int[] firstPageOf = new int[job.records().size() + 1];
    Arrays.fill(firstPageOf, -1);
    for (int index = 0; index < pageRecords.size(); index++) {
      for (int number : pageRecords.get(index)) {
        if (number >= 1 && number < firstPageOf.length && firstPageOf[number] < 0) {
          firstPageOf[number] = firstPage + index;
        }
      }
    }
    List<DocumentOutline.RecordMark> records = new ArrayList<>();
    for (int number = 1; number < firstPageOf.length; number++) {
      if (firstPageOf[number] >= 0) {
        records.add(new DocumentOutline.RecordMark(recordTitle(job, number, options), firstPageOf[number]));
      }
    }
    return new DocumentOutline.FormMarks(job.definition().title(), records);
  }

  /** しおりの、印字データ1件の題名。bookmarkField の値があればそれ、なければ「N 件目」。 */
  private static String recordTitle(FormJob job, int number, RenderOptions options) {
    Object value =
        options.bookmarkField() == null ? null : job.records().get(number - 1).values().get(options.bookmarkField());
    String text = value == null ? "" : dev.paperloom.pdf.values.ScalarValues.toJsString(value);
    return text.isBlank() ? number + " 件目" : text;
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

  private static void drawPage(
      FormDefinition definition,
      RenderPage page,
      RenderOptions options,
      PDDocument document,
      FontSession session,
      ImageStore images)
      throws IOException {
    FormDefinition.Paper paper = definition.paper();
    PDPage pdfPage =
        new PDPage(new PDRectangle((float) Units.mmToPt(paper.widthMm()), (float) Units.mmToPt(paper.heightMm())));
    document.addPage(pdfPage);
    try (PDPageContentStream stream = new PDPageContentStream(document, pdfPage)) {
      Canvas canvas = new Canvas(stream, paper.heightMm());
      drawBackground(definition, page.scope(), options, canvas, session, images);
      // 印字位置の補正は内容だけをずらす（下地は用紙に印刷済みのものを表すので動かさない）。
      canvas.save();
      canvas.translate(options.printOffsetXMm(), options.printOffsetYMm());
      double margin = contentOriginMm(paper);
      if (page.isLabelSheet()) {
        LabelGrid grid = LabelGrid.of(definition.pagination());
        for (RenderPage.RenderLabel label : page.labels()) {
          Rect area = new Rect(margin + label.xMm(), margin + label.yMm(), grid.labelWidthMm(), grid.labelHeightMm());
          drawBody(definition, label.scope(), area, canvas, session, images);
        }
      } else {
        Rect area = new Rect(margin, margin, paper.contentWidthMm(), paper.contentHeightMm());
        drawBody(definition, page.scope(), area, canvas, session, images);
      }
      canvas.restore();
    }
  }

  /**
   * flow の帳票。1件（複写式なら1部）ずつ本体をページに分け、総ページ数が決まってから描く。
   * ページ番号は、その帳票の全ページを通して数える。
   *
   * @return 描いたページごとの、そのページの印字データの scope
   */
  private static List<RenderScope> drawFlow(
      FormDefinition definition,
      List<RenderPage> records,
      RenderOptions options,
      PDDocument document,
      FontSession session,
      ImageStore images)
      throws IOException {
    FormDefinition.Paper paper = definition.paper();
    double margin = contentOriginMm(paper);
    double areaWidthMm = Units.pxToMm(Math.round(Units.mmToPx(paper.widthMm()))) - margin * 2;
    // 描ける領域がない用紙（検証では layout.out_of_bounds）を検証を止めて描いても、ページ分けが終わるよう下限を設ける。
    double areaHeightPx =
        Math.max(
            Math.round(Units.mmToPx(paper.heightMm())) - Math.round(Units.mmToPx(paper.marginMm())) * 2,
            FlowDrawer.MIN_PAGE_HEIGHT_PX);
    List<RenderScope> scopes = new ArrayList<>();
    List<FlowDrawer.Page> flowPages = new ArrayList<>();
    for (RenderPage record : records) {
      DrawContext layout = contextOf(definition, record.scope(), null, session, images);
      for (FlowDrawer.Page page : FlowDrawer.paginate(definition.body(), areaWidthMm, areaHeightPx, layout)) {
        scopes.add(record.scope());
        flowPages.add(page);
      }
    }
    JsonObject pageNumber = definition.pagination().has("pageNumber") ? definition.pagination().object("pageNumber") : null;
    for (int index = 0; index < flowPages.size(); index++) {
      PDPage pdfPage =
          new PDPage(new PDRectangle((float) Units.mmToPt(paper.widthMm()), (float) Units.mmToPt(paper.heightMm())));
      document.addPage(pdfPage);
      try (PDPageContentStream stream = new PDPageContentStream(document, pdfPage)) {
        Canvas canvas = new Canvas(stream, paper.heightMm());
        DrawContext context = contextOf(definition, scopes.get(index), canvas, session, images);
        canvas.save();
        canvas.translate(options.printOffsetXMm(), options.printOffsetYMm());
        FlowDrawer.draw(flowPages.get(index), new Rect(margin, margin, areaWidthMm, Units.pxToMm(areaHeightPx)), context);
        if (pageNumber != null) {
          FlowDrawer.drawPageNumber(
              pageNumber, index + 1, flowPages.size(), paper.widthMm(), paper.heightMm(), paper.marginMm(), context);
        }
        canvas.restore();
      }
    }
    return scopes;
  }

  /** 下地を用紙全体に描く。印刷しない下地（print: false）は、previewBackground のときだけ描く。 */
  private static void drawBackground(
      FormDefinition definition,
      RenderScope scope,
      RenderOptions options,
      Canvas canvas,
      FontSession session,
      ImageStore images) {
    JsonObject background = definition.background();
    if (background == null || (!background.bool("print", Defaults.BACKGROUND_PRINT) && !options.previewBackground())) {
      return;
    }
    FormDefinition.Paper paper = definition.paper();
    DrawContext context = contextOf(definition, scope, canvas, session, images);
    SheetDecorations.background(background, new Rect(0, 0, paper.widthMm(), paper.heightMm()), context);
  }

  /** 帳票の本体（box）を、描ける領域（ラベルなら1枚分）に描く。はみ出しは切る。透かしは本体の上に重ねる。 */
  private static void drawBody(
      FormDefinition definition, RenderScope scope, Rect area, Canvas canvas, FontSession session, ImageStore images) {
    JsonObject body = definition.body();
    DrawContext context = contextOf(definition, scope, canvas, session, images);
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

  private static DrawContext contextOf(
      FormDefinition definition, RenderScope scope, Canvas canvas, FontSession session, ImageStore images) {
    int rowsPerPage = "fixedRows".equals(definition.mode()) ? definition.pagination().integer("rowsPerPage", 0) : 0;
    Map<String, JsonObject> formats = definition.formats();
    double pixelOriginY = contentOriginMm(definition.paper());
    return new DrawContext(canvas, session, images, scope, formats, definition.font(), rowsPerPage, pixelOriginY);
  }

  /**
   * 描ける領域の左上の位置（用紙の端から。mm）。余白を px（1/96 インチ）の整数に丸めた位置に置き、
   * 文字のベースラインを px の整数にそろえる基準にする。
   */
  static double contentOriginMm(FormDefinition.Paper paper) {
    return Units.pxToMm(Math.round(Units.mmToPx(paper.marginMm())));
  }

  /** PaperloomPdf を組み立てる。 */
  public static final class Builder {

    private FontLibrary fonts;
    private Function<String, byte[]> assets = src -> null;
    private boolean validates = true;

    private Builder() {}

    /** 帳票の書体の TTF。必須。 */
    public Builder fonts(FontLibrary library) {
      this.fonts = library;
      return this;
    }

    /** 画像（image 部品の src）を読む関数。src から画像のバイト列を返す。見つからなければ null。 */
    public Builder assets(Function<String, byte[]> loader) {
      this.assets = loader;
      return this;
    }

    /** 画像をフォルダから読む。src はこのフォルダからの相対パス。 */
    public Builder assetDirectory(Path directory) {
      Path root = directory.toAbsolutePath().normalize();
      this.assets =
          src -> {
            Path file = root.resolve(src).normalize();
            if (!file.startsWith(root) || !Files.isRegularFile(file)) {
              return null;
            }
            try {
              return Files.readAllBytes(file);
            } catch (IOException error) {
              return null;
            }
          };
      return this;
    }

    /**
     * 描く前に帳票定義と印字データを検証するか。省略すると true（エラーがあれば ValidationException）。
     * 検証済みのものを大量に描くときは false にすると、検証の分だけ速くなる。
     */
    public Builder validate(boolean enabled) {
      this.validates = enabled;
      return this;
    }

    public PaperloomPdf build() {
      return new PaperloomPdf(Objects.requireNonNull(fonts, "fonts を指定してください"), assets, validates);
    }
  }
}
