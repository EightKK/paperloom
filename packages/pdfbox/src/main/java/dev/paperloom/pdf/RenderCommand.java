package dev.paperloom.pdf;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.text.FontLibrary;
import dev.paperloom.pdf.trace.RenderTrace;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.PaperloomValidator;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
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
 *     [--replace]                                … --split の出力先に残っている前の番号付きのファイルを消してから作る
 *     [--pdfa] [--title 題名] [--author 作成者] [--low-memory]
 *     [--user-password 開くときのパスワード] [--owner-password 権限者のパスワード]
 *     [--no-print] [--no-copy] [--no-edit]
 *     [--preview-background] [--offset 右mm,下mm] [--check]
 *     [--strict]                                 … 描けない部品や文字があれば PDF を作らない（終了コード 1）
 *     [--trace 記録.json [--trace-values]]       … どこに何を描いたかの記録も書き出す（値は --trace-values のときだけ）
 *     [--printer-language sbpl|zpl --dpi 203 [--copies 部数]]
 *                                                … PDF の代わりにラベルプリンタの言語のデータを書き出す
 * </pre>
 *
 * <p>検証の問題と、描くときに見つけた問題（描けなかった部品。{@link RenderIssue}）を標準エラーに出す。
 * 描けなかった部品は、既定では代わりの印を描いて PDF を作り（終了コード 0）、--strict ではファイルを1つも作らない。
 *
 * <p>--split の出力先に、前の実行の番号付きのファイル（出力-003.pdf など）が残っていれば、今回の分と混ざらないよう、
 * 何も書かずに一覧を出して止める（--replace を付けたときだけ、それらを消してから作る。{@link SplitOutputs}）。
 *
 * <p>終了コードは、0 が成功、1 が帳票定義か印字データのエラー（--strict では描けない部品も）、2 が使い方の誤り
 * （--split の出力先に前の番号付きのファイルが残っているときも）。引数の読み方は {@link RenderArguments}。
 */
public final class RenderCommand {

  static final int EXIT_OK = 0;
  static final int EXIT_INVALID = 1;
  static final int EXIT_USAGE = 2;

  private RenderCommand() {}

  /** FontBox の「cmap の形式 14 は読まない」の警告を出さない（字形の選択には使わないので害はない）。 */
  private static final Logger FONTBOX_LOG = Logger.getLogger("org.apache.fontbox");

  public static void main(String[] arguments) throws IOException {
    FONTBOX_LOG.setLevel(Level.SEVERE);
    System.exit(run(arguments, System.err));
  }

  /**
   * コマンドを実行する。テストから終了コードを確かめられるよう、プロセスは終わらせない。
   *
   * @param err 検証の問題と使い方を書き出す先
   * @return 終了コード
   */
  static int run(String[] arguments, PrintStream err) throws IOException {
    RenderArguments parsed;
    AtomicReference<RenderTrace> trace = new AtomicReference<>();
    try {
      parsed = RenderArguments.parse(arguments, err::println, trace::set);
    } catch (IllegalStateException error) {
      err.println(error.getMessage());
      return EXIT_USAGE;
    }
    if (parsed == null) {
      err.println(RenderArguments.USAGE);
      return EXIT_USAGE;
    }
    if (staleOutputsRemain(parsed, err)) {
      return EXIT_USAGE;
    }
    PaperloomPdf renderer = rendererOf(parsed);
    List<FormJob> jobs = jobsOf(parsed);
    boolean failed = false;
    for (FormJob job : jobs) {
      List<Issue> issues = renderer.validate(job.definition(), job.records());
      issues.forEach(err::println);
      failed |= PaperloomValidator.hasErrors(issues);
    }
    if (failed) {
      return EXIT_INVALID;
    }
    if (parsed.checkOnly()) {
      return EXIT_OK;
    }
    try {
      write(renderer, jobs, parsed);
      writeTrace(trace.get(), parsed.trace());
    } catch (RenderException error) {
      // 問題は描くときに標準エラーへ出した（onRenderIssue）。
      return EXIT_INVALID;
    } catch (IllegalArgumentException error) {
      // ラベルプリンタの言語で描けない大きさのページ。解像度と部数は引数を読むときに確かめている。
      if (parsed.printerLanguage() == null) {
        throw error;
      }
      err.println(error.getMessage());
      return EXIT_INVALID;
    }
    return EXIT_OK;
  }

  /**
   * --split の出力先に、前の実行の番号付きのファイルが残っているか。残っていれば一覧を出す。
   * 書体を読む・描くより前に確かめ、何も書かずに止める（--replace なら消すので、--check なら書かないので確かめない）。
   */
  private static boolean staleOutputsRemain(RenderArguments parsed, PrintStream err) throws IOException {
    if (parsed.split() == 0 || parsed.replace() || parsed.checkOnly()) {
      return false;
    }
    List<Path> stale = new SplitOutputs(parsed.output()).existing();
    if (stale.isEmpty()) {
      return false;
    }
    err.println(
        "--split の出力先に、前に作った番号付きのファイルが残っています。今回のファイルと混ざらないよう、"
            + "消すか別の出力先にしてください（--replace を付けると、これらを消してから作ります）");
    stale.forEach(file -> err.println("  " + file));
    return true;
  }

  private static PaperloomPdf rendererOf(RenderArguments parsed) {
    FontLibrary library = FontLibrary.fromDirectory(parsed.fonts());
    for (Path fallback : parsed.fallbackFonts()) {
      library = library.withFallback(fallback);
    }
    PaperloomPdf.Builder builder = PaperloomPdf.builder().fonts(library);
    if (parsed.assets() != null) {
      builder.assetDirectory(parsed.assets());
    }
    return builder.build();
  }

  private static List<FormJob> jobsOf(RenderArguments parsed) {
    List<FormJob> jobs = new ArrayList<>();
    jobs.add(
        new FormJob(
            DefinitionLoader.load(parsed.definition()),
            FormData.listFromFile(parsed.data()),
            parsed.options().labelSkip()));
    for (Path[] pair : parsed.also()) {
      jobs.add(FormJob.of(DefinitionLoader.load(pair[0]), FormData.listFromFile(pair[1])));
    }
    return jobs;
  }

  private static void write(PaperloomPdf renderer, List<FormJob> jobs, RenderArguments parsed) throws IOException {
    Path output = parsed.output();
    if (parsed.split() > 0) {
      SplitOutputs outputs = new SplitOutputs(output);
      renderer.renderEach(jobs.get(0).definition(), jobs.get(0).records(), parsed.split(), parsed.options(),
          (index, chunk) -> outputs.open(index + 1, parsed.replace()));
      return;
    }
    if (parsed.printerLanguage() != null) {
      ByteArrayOutputStream pdf = new ByteArrayOutputStream();
      renderer.renderAll(jobs, parsed.options(), pdf);
      byte[] data =
          LabelPrinterData.create(pdf.toByteArray(), parsed.printerLanguage(), parsed.dpi(), parsed.copies());
      Files.write(output, data);
      return;
    }
    try (OutputStream stream = new LazyFileOutputStream(output)) {
      renderer.renderAll(jobs, parsed.options(), stream);
    }
  }

  /** 描画の記録を書き出す。PDF を書き終えてから書き、描けなかった PDF の記録が残らないようにする。 */
  private static void writeTrace(RenderTrace trace, Path file) throws IOException {
    if (file != null) {
      Files.writeString(file, trace.toJson() + "\n");
    }
  }
}
