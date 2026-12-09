package dev.paperloom.pdf;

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
 * @param checkOnly 検証だけをするか
 * @param options 描くときの指定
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
    boolean checkOnly,
    RenderOptions options) {

  static final String USAGE =
      "使い方: RenderCommand 帳票定義.json 印字データ.json 出力.pdf --fonts フォントのフォルダ"
          + " [--assets 画像のフォルダ] [--fallback-font TTF] [--label-skip 面の数]"
          + " [--also 帳票定義.json 印字データ.json] [--split 件数 [--replace]]"
          + " [--pdfa] [--title 題名] [--author 作成者] [--low-memory]"
          + " [--user-password PW] [--owner-password PW] [--no-print] [--no-copy] [--no-edit]"
          + " [--preview-background] [--offset 右mm,下mm] [--check] [--strict]"
          + "（--also と --split は一緒に使えません。--replace は --split と一緒に使います）";

  /**
   * 引数を読む。
   *
   * @param renderIssues 描くときに見つけた問題を受け取る関数（{@link RenderOptions.Builder#onRenderIssue}）
   * @return 使い方の誤り（帳票定義・印字データ・出力の3つと --fonts がない、--also と --split を一緒に使う、
   *     --replace を --split なしで使う）なら null
   * @throws IllegalStateException 一緒に使えない描き方の指定（PDF/A と暗号化など。{@link RenderOptions.Builder#build()}）
   */
  static RenderArguments parse(String[] arguments, Consumer<RenderIssue> renderIssues) {
    Reader reader = new Reader();
    reader.options.onRenderIssue(renderIssues);
    for (int index = 0; index < arguments.length; index++) {
      index = reader.read(arguments, index);
    }
    List<String> positional = reader.positional;
    if (positional.size() != 3
        || reader.fonts == null
        || (reader.split > 0 && !reader.also.isEmpty())
        || (reader.replace && reader.split == 0)) {
      return null;
    }
    if (reader.protects) {
      reader.options.protection(reader.protection.build());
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
        reader.checkOnly,
        reader.options.build());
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
    private boolean checkOnly;
    private boolean replace;
    private int split;

    /** @return 読み終えた最後の引数の位置（値を取る指定は、値の位置） */
    int read(String[] arguments, int index) {
      switch (arguments[index]) {
        case "--fonts" -> fonts = Path.of(arguments[++index]);
        case "--assets" -> assets = Path.of(arguments[++index]);
        case "--fallback-font" -> fallbacks.add(Path.of(arguments[++index]));
        case "--label-skip" -> options.labelSkip(Integer.parseInt(arguments[++index]));
        case "--preview-background" -> options.previewBackground(true);
        case "--check" -> checkOnly = true;
        case "--strict" -> options.strict(true);
        case "--offset" -> {
          String[] offset = arguments[++index].split(",", -1);
          options.printOffsetMm(Double.parseDouble(offset[0]), Double.parseDouble(offset[1]));
        }
        case "--also" -> also.add(new Path[] {Path.of(arguments[++index]), Path.of(arguments[++index])});
        case "--split" -> split = Integer.parseInt(arguments[++index]);
        case "--replace" -> replace = true;
        case "--pdfa" -> options.pdfA(true);
        case "--title" -> options.title(arguments[++index]);
        case "--author" -> options.author(arguments[++index]);
        case "--low-memory" -> options.lowMemory(true);
        default -> {
          int next = readProtection(arguments, index);
          if (next < 0) {
            positional.add(arguments[index]);
          } else {
            index = next;
          }
        }
      }
      return index;
    }

    /** パスワードと制限の指定。@return 読み終えた最後の引数の位置。パスワードと制限の指定でなければ -1 */
    private int readProtection(String[] arguments, int index) {
      switch (arguments[index]) {
        case "--user-password" -> protection.userPassword(arguments[++index]);
        case "--owner-password" -> protection.ownerPassword(arguments[++index]);
        case "--no-print" -> protection.allowPrinting(false);
        case "--no-copy" -> protection.allowCopying(false);
        case "--no-edit" -> protection.allowEditing(false);
        default -> {
          return -1;
        }
      }
      protects = true;
      return index;
    }
  }
}
