package dev.paperloom.pdf;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.text.FontLibrary;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.PaperloomValidator;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * コマンドラインから PDF を作る（動作の確認や、バッチから呼ぶとき用）。
 *
 * <pre>
 * java -cp ... dev.paperloom.pdf.RenderCommand 帳票定義.json 印字データ.json 出力.pdf --fonts フォントのフォルダ
 *     [--assets 画像のフォルダ] [--fallback-font 代わりのフォント.ttf] [--label-skip 3]
 *     [--also 帳票定義2.json 印字データ2.json]   … 別の帳票を同じ PDF の後ろに足す（何度でも）
 *     [--split 件数]                             … 印字データを件数ずつ別の PDF にする（出力-001.pdf など）
 *     [--pdfa] [--title 題名] [--author 作成者] [--low-memory]
 *     [--user-password 開くときのパスワード] [--owner-password 権限者のパスワード]
 *     [--no-print] [--no-copy] [--no-edit]
 *     [--preview-background] [--offset 右mm,下mm] [--check]
 * </pre>
 */
public final class RenderCommand {

  private RenderCommand() {}

  /** FontBox の「cmap の形式 14 は読まない」の警告を出さない（字形の選択には使わないので害はない）。 */
  private static final Logger FONTBOX_LOG = Logger.getLogger("org.apache.fontbox");

  public static void main(String[] arguments) throws IOException {
    FONTBOX_LOG.setLevel(Level.SEVERE);
    List<String> positional = new ArrayList<>();
    List<Path[]> extra = new ArrayList<>();
    Path fonts = null;
    Path assets = null;
    List<Path> fallbacks = new ArrayList<>();
    RenderOptions.Builder options = RenderOptions.builder();
    PdfProtection.Builder protection = PdfProtection.builder();
    boolean protect = false;
    boolean checkOnly = false;
    int split = 0;
    for (int index = 0; index < arguments.length; index++) {
      switch (arguments[index]) {
        case "--fonts" -> fonts = Path.of(arguments[++index]);
        case "--assets" -> assets = Path.of(arguments[++index]);
        case "--fallback-font" -> fallbacks.add(Path.of(arguments[++index]));
        case "--label-skip" -> options.labelSkip(Integer.parseInt(arguments[++index]));
        case "--preview-background" -> options.previewBackground(true);
        case "--check" -> checkOnly = true;
        case "--offset" -> {
          String[] offset = arguments[++index].split(",", -1);
          options.printOffsetMm(Double.parseDouble(offset[0]), Double.parseDouble(offset[1]));
        }
        case "--also" -> extra.add(new Path[] {Path.of(arguments[++index]), Path.of(arguments[++index])});
        case "--split" -> split = Integer.parseInt(arguments[++index]);
        case "--pdfa" -> options.pdfA(true);
        case "--title" -> options.title(arguments[++index]);
        case "--author" -> options.author(arguments[++index]);
        case "--low-memory" -> options.lowMemory(true);
        case "--user-password" -> {
          protection.userPassword(arguments[++index]);
          protect = true;
        }
        case "--owner-password" -> {
          protection.ownerPassword(arguments[++index]);
          protect = true;
        }
        case "--no-print" -> {
          protection.allowPrinting(false);
          protect = true;
        }
        case "--no-copy" -> {
          protection.allowCopying(false);
          protect = true;
        }
        case "--no-edit" -> {
          protection.allowEditing(false);
          protect = true;
        }
        default -> positional.add(arguments[index]);
      }
    }
    if (positional.size() != 3 || fonts == null || (split > 0 && !extra.isEmpty())) {
      System.err.println(
          "使い方: RenderCommand 帳票定義.json 印字データ.json 出力.pdf --fonts フォントのフォルダ"
              + " [--assets 画像のフォルダ] [--fallback-font TTF] [--label-skip 面の数]"
              + " [--also 帳票定義.json 印字データ.json] [--split 件数]"
              + " [--pdfa] [--title 題名] [--author 作成者] [--low-memory]"
              + " [--user-password PW] [--owner-password PW] [--no-print] [--no-copy] [--no-edit]"
              + " [--preview-background] [--offset 右mm,下mm] [--check]"
              + "（--also と --split は一緒に使えません）");
      System.exit(2);
    }
    if (protect) {
      options.protection(protection.build());
    }
    FontLibrary library = FontLibrary.fromDirectory(fonts);
    for (Path fallback : fallbacks) {
      library = library.withFallback(fallback);
    }
    PaperloomPdf.Builder builder = PaperloomPdf.builder().fonts(library);
    if (assets != null) {
      builder.assetDirectory(assets);
    }
    PaperloomPdf renderer = builder.build();
    RenderOptions built;
    try {
      built = options.build();
    } catch (IllegalStateException error) {
      System.err.println(error.getMessage());
      System.exit(2);
      return;
    }
    List<FormJob> jobs = new ArrayList<>();
    jobs.add(new FormJob(
        DefinitionLoader.load(Path.of(positional.get(0))), FormData.listFromFile(Path.of(positional.get(1))), built.labelSkip()));
    for (Path[] pair : extra) {
      jobs.add(FormJob.of(DefinitionLoader.load(pair[0]), FormData.listFromFile(pair[1])));
    }
    boolean failed = false;
    for (FormJob job : jobs) {
      List<Issue> issues = renderer.validate(job.definition(), job.records());
      issues.forEach(issue -> System.err.println(issue));
      failed |= PaperloomValidator.hasErrors(issues);
    }
    if (checkOnly || failed) {
      System.exit(failed ? 1 : 0);
    }
    Path output = Path.of(positional.get(2));
    if (split > 0) {
      renderer.renderEach(jobs.get(0).definition(), jobs.get(0).records(), split, built,
          (index, chunk) -> Files.newOutputStream(numbered(output, index + 1)));
      return;
    }
    try (OutputStream stream = Files.newOutputStream(output)) {
      renderer.renderAll(jobs, built, stream);
    }
  }

  /** 出力.pdf → 出力-001.pdf。 */
  private static Path numbered(Path output, int number) {
    String name = output.getFileName().toString();
    int dot = name.lastIndexOf('.');
    String stem = dot < 0 ? name : name.substring(0, dot);
    String extension = dot < 0 ? ".pdf" : name.substring(dot);
    return output.resolveSibling(String.format(Locale.ROOT, "%s-%03d%s", stem, number, extension));
  }
}
