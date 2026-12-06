package dev.paperloom.pdf;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.draw.ImageStore;
import dev.paperloom.pdf.text.FontLibrary;
import dev.paperloom.pdf.text.FontSession;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.PaperloomValidator;
import dev.paperloom.pdf.validation.ValidationException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;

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
 * ページの描き方は {@link PageDrawer}、しおりは {@link DocumentOutline}。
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
