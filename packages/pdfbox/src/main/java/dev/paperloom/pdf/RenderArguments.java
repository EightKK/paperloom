package dev.paperloom.pdf;

import dev.paperloom.pdf.trace.RenderTrace;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * コマンドライン（{@link RenderCommand}）の引数を読んだもの。
 *
 * @param definition 帳票定義のファイル
 * @param data 印字データのファイル
 * @param output 出力する PDF のファイル
 * @param fonts 書体のフォルダ
 * @param assets 画像のフォルダ（なければ null）
 * @param fallbackFonts 書体にない文字を描くフォント
 * @param also 同じ PDF の後ろに足す帳票（帳票定義と印字データのファイルの組）
 * @param split 印字データを何件ずつ別の PDF にするか（0 なら分けない）
 * @param replace --split の出力先に残っている、前の実行の番号付きのファイルを消してから書き出すか
 * @param trace 描画の記録（JSON）を書き出すファイル（なければ null）
 * @param checkOnly 検証だけをするか
 * @param options 描くときの指定
 * @param printerLanguage PDF の代わりに書き出すラベルプリンタの言語（PDF なら null）
 * @param dpi ラベルプリンタの解像度（printerLanguage があるときだけ使う）
 * @param copies ラベルプリンタの部数（printerLanguage があるときだけ使う）
 */
record RenderArguments(
    Path definition,
    Path data,
    Path output,
    Path fonts,
    Path assets,
    List<Path> fallbackFonts,
    List<Path[]> also,
    int split,
    boolean replace,
    Path trace,
    boolean checkOnly,
    RenderOptions options,
    LabelPrinterData.Language printerLanguage,
    int dpi,
    int copies) {

  static final String USAGE =
      "使い方: RenderCommand 帳票定義.json 印字データ.json 出力.pdf --fonts フォントのフォルダ"
          + " [--assets 画像のフォルダ] [--fallback-font TTF] [--label-skip 面の数]"
          + " [--also 帳票定義.json 印字データ.json] [--split 件数 [--replace]]"
          + " [--pdfa] [--title 題名] [--author 作成者] [--low-memory]"
          + " [--user-password PW] [--owner-password PW] [--no-print] [--no-copy] [--no-edit]"
          + " [--preview-background] [--offset 右mm,下mm] [--check] [--strict]"
          + " [--trace 記録.json [--trace-values]]"
          + " [--printer-language sbpl|zpl --dpi 解像度 [--copies 部数]]"
          + "（--also と --split は一緒に使えません。--replace は --split と一緒に使います。"
          + "--trace は --also・--split と一緒に使えません。--trace-values は --trace と一緒に使います。"
          + "--printer-language と --dpi は一緒に使い、--split・--pdfa・パスワードと制限とは一緒に使えません）";

  /**
   * 引数を読む。
   *
   * @param renderIssues 描くときに見つけた問題を受け取る関数（{@link RenderOptions.Builder#onRenderIssue}）
   * @param renderTraces --trace を指定したときに、描画の記録を受け取る関数
   * @return 使い方の誤り（帳票定義・印字データ・出力の3つと --fonts がない、--also と --split を一緒に使う、
   *     --replace を --split なしで使う、--trace を --also・--split と一緒に使う、--trace-values を --trace なしで使う、
   *     --printer-language と --dpi の片方だけ、ラベルプリンタの言語を
   *     --split・--pdfa・パスワードと制限と一緒に使う、解像度か部数が範囲の外）なら null
   * @throws IllegalStateException 一緒に使えない描き方の指定（PDF/A と暗号化など。{@link RenderOptions.Builder#build()}）、
   *     知らないラベルプリンタの言語、値のない指定、数でない値や範囲の外の値
   */
  static RenderArguments parse(
      String[] arguments, Consumer<RenderIssue> renderIssues, Consumer<RenderTrace> renderTraces) {
    Reader reader = new Reader(arguments);
    reader.options.onRenderIssue(renderIssues);
    reader.readAll();
    List<String> positional = reader.positional;
    if (positional.size() != 3
        || reader.fonts == null
        || (reader.split > 0 && !reader.also.isEmpty())
        || (reader.replace && reader.split == 0)
        || !traceUsable(reader)
        || !printerLanguageUsable(reader)) {
      return null;
    }
    if (reader.protects) {
      reader.options.protection(reader.protection.build());
    }
    if (reader.printerLanguage != null) {
      // バーコードをプリンタのドットの格子に揃えて描く（LabelPrinterData）。
      reader.options.labelPrinterDpi(reader.dpi);
    }
    if (reader.trace != null) {
      reader.options.onRenderTrace(renderTraces).traceValues(reader.traceValues);
    }
    return new RenderArguments(
        Path.of(positional.get(0)),
        Path.of(positional.get(1)),
        Path.of(positional.get(2)),
        reader.fonts,
        reader.assets,
        List.copyOf(reader.fallbacks),
        List.copyOf(reader.also),
        reader.split,
        reader.replace,
        reader.trace,
        reader.checkOnly,
        reader.options.build(),
        reader.printerLanguage,
        reader.dpi,
        reader.copies);
  }

  /** 記録のファイルは帳票1つ分なので、複数の帳票や PDF を作る指定とは一緒に使えない。 */
  private static boolean traceUsable(Reader reader) {
    return reader.trace == null ? !reader.traceValues : reader.also.isEmpty() && reader.split == 0;
  }

  /**
   * ラベルプリンタの言語の指定が使えるか。解像度は既定を持たないので、言語と解像度は必ず一緒に指定する。
   * PDF/A・暗号化は PDF だけの指定で、--split は1つのファイルに書く処理と合わないので、一緒には使えない。
   */
  private static boolean printerLanguageUsable(Reader reader) {
    if (reader.printerLanguage == null) {
      return reader.dpi == 0 && reader.copies == 1;
    }
    return reader.dpi >= PdfImages.MIN_DPI
        && reader.dpi <= PdfImages.MAX_DPI
        && reader.copies >= 1
        && reader.copies <= LabelPrinterData.MAX_COPIES
        && reader.split == 0
        && !reader.pdfA
        && !reader.protects;
  }

  /** 引数を前から1つずつ読む。 */
  private static final class Reader {

    private final List<String> positional = new ArrayList<>();
    private final List<Path[]> also = new ArrayList<>();
    private final List<Path> fallbacks = new ArrayList<>();
    private final RenderOptions.Builder options = RenderOptions.builder();
    private final PdfProtection.Builder protection = PdfProtection.builder();
    private Path fonts;
    private Path assets;
    private boolean protects;
    private Path trace;
    private boolean traceValues;
    private boolean checkOnly;
    private boolean replace;
    private int split;
    private boolean pdfA;
    private LabelPrinterData.Language printerLanguage;
    private int dpi;
    private int copies = 1;

    private final String[] arguments;
    /** 次に読む引数の位置。 */
    private int position;
    /** いま読んでいる指定の名前（誤りの文に書く）。 */
    private String option;

    Reader(String[] arguments) {
      this.arguments = arguments;
    }

    void readAll() {
      while (position < arguments.length) {
        option = arguments[position++];
        if (!readOption() && !readProtection()) {
          positional.add(option);
        }
      }
    }

    /** @return 読んだか。パスワードと制限の指定か、ファイルの名前なら false */
    private boolean readOption() {
      switch (option) {
        case "--fonts" -> fonts = Path.of(value());
        case "--assets" -> assets = Path.of(value());
        case "--fallback-font" -> fallbacks.add(Path.of(value()));
        case "--label-skip" -> options.labelSkip(integer());
        case "--preview-background" -> options.previewBackground(true);
        case "--check" -> checkOnly = true;
        case "--trace" -> trace = Path.of(value());
        case "--trace-values" -> traceValues = true;
        case "--strict" -> options.strict(true);
        case "--offset" -> readOffset();
        case "--also" -> also.add(new Path[] {Path.of(value()), Path.of(value())});
        case "--split" -> readSplit();
        case "--replace" -> replace = true;
        case "--pdfa" -> {
          options.pdfA(true);
          pdfA = true;
        }
        case "--printer-language" -> printerLanguage = language(value());
        case "--dpi" -> dpi = integer();
        case "--copies" -> copies = integer();
        case "--title" -> options.title(value());
        case "--author" -> options.author(value());
        case "--low-memory" -> options.lowMemory(true);
        default -> {
          return false;
        }
      }
      return true;
    }

    /** 指定の後ろの値。 */
    private String value() {
      if (position >= arguments.length) {
        throw new IllegalStateException(option + " の値がありません");
      }
      return arguments[position++];
    }

    private int integer() {
      String text = value();
      try {
        return Integer.parseInt(text);
      } catch (NumberFormatException error) {
        throw new IllegalStateException(option + " は整数にしてください：" + text, error);
      }
    }

    private void readSplit() {
      split = integer();
      if (split < 1) {
        throw new IllegalStateException(option + " は 1 以上にしてください：" + split);
      }
    }

    private void readOffset() {
      String text = value();
      String[] parts = text.split(",", -1);
      if (parts.length != 2) {
        throw offsetError(text);
      }
      try {
        double x = Double.parseDouble(parts[0]);
        double y = Double.parseDouble(parts[1]);
        // parseDouble は NaN と Infinity も読む。位置には使えない。
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
          throw offsetError(text);
        }
        options.printOffsetMm(x, y);
      } catch (NumberFormatException error) {
        throw offsetError(text);
      }
    }

    private IllegalStateException offsetError(String text) {
      return new IllegalStateException(option + " は「右mm,下mm」の2つの数にしてください：" + text);
    }

    /** ラベルプリンタの言語の名前（sbpl・zpl。大文字でもよい）。 */
    private static LabelPrinterData.Language language(String name) {
      return switch (name.toLowerCase(java.util.Locale.ROOT)) {
        case "sbpl" -> LabelPrinterData.Language.SBPL;
        case "zpl" -> LabelPrinterData.Language.ZPL;
        default -> throw new IllegalStateException("--printer-language は sbpl か zpl にしてください：" + name);
      };
    }

    /** @return 読んだか。パスワードと制限の指定でなければ false */
    private boolean readProtection() {
      switch (option) {
        case "--user-password" -> protection.userPassword(value());
        case "--owner-password" -> protection.ownerPassword(value());
        case "--no-print" -> protection.allowPrinting(false);
        case "--no-copy" -> protection.allowCopying(false);
        case "--no-edit" -> protection.allowEditing(false);
        default -> {
          return false;
        }
      }
      protects = true;
      return true;
    }
  }
}
