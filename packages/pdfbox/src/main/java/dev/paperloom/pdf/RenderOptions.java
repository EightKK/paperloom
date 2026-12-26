package dev.paperloom.pdf;

import dev.paperloom.pdf.trace.RenderTrace;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 描くときの指定。帳票定義ではなく、印刷する環境や用途ごとに変える値を持つ。
 *
 * <pre>{@code
 * RenderOptions options = RenderOptions.builder()
 *     .labelSkip(5)                    // ラベル用紙の使用済みの面を飛ばす
 *     .printOffsetMm(0.5, -0.3)        // プリンタの印字位置のずれを補正する
 *     .pdfA(true)                      // 長期保存用の PDF/A-2b にする
 *     .build();
 * }</pre>
 */
public final class RenderOptions {

  /** 何も指定しないときの値。 */
  public static final RenderOptions DEFAULT = builder().build();

  private final int labelSkip;
  private final boolean previewBackground;
  private final double printOffsetXMm;
  private final double printOffsetYMm;
  private final boolean pdfA;
  private final PdfProtection protection;
  private final boolean lowMemory;
  private final int labelPrinterDpi;
  private final String title;
  private final String author;
  private final boolean bookmarks;
  private final String bookmarkField;
  private final List<AppendedPdf> appendedPdfs;
  private final boolean strict;
  private final Consumer<RenderIssue> renderIssueListener;
  private final Consumer<RenderTrace> renderTraceListener;
  private final boolean traceValues;

  /**
   * 帳票の後ろにつなぐ PDF（約款・図面など）。
   *
   * @param title しおりの題名
   * @param pdf PDF のバイト列
   */
  public record AppendedPdf(String title, byte[] pdf) {}

  private RenderOptions(Builder builder) {
    this.labelSkip = builder.labelSkip;
    this.previewBackground = builder.previewBackground;
    this.printOffsetXMm = builder.printOffsetXMm;
    this.printOffsetYMm = builder.printOffsetYMm;
    this.pdfA = builder.pdfA;
    this.protection = builder.protection;
    this.lowMemory = builder.lowMemory;
    this.labelPrinterDpi = builder.labelPrinterDpi;
    this.title = builder.title;
    this.author = builder.author;
    this.bookmarks = builder.bookmarks;
    this.bookmarkField = builder.bookmarkField;
    this.appendedPdfs = List.copyOf(builder.appendedPdfs);
    this.strict = builder.strict;
    this.renderIssueListener = builder.renderIssueListener;
    this.renderTraceListener = builder.renderTraceListener;
    this.traceValues = builder.traceValues;
  }

  public static Builder builder() {
    return new Builder();
  }

  /** labelSheet の帳票で、1枚目の用紙の使用済みの面の数。 */
  public int labelSkip() {
    return labelSkip;
  }

  /** 印刷しない下地（background の print: false）も描くか。画面で確かめる PDF を作るときに使う。 */
  public boolean previewBackground() {
    return previewBackground;
  }

  /** 内容を右へずらす距離（mm）。下地は動かさない。 */
  public double printOffsetXMm() {
    return printOffsetXMm;
  }

  /** 内容を下へずらす距離（mm）。下地は動かさない。 */
  public double printOffsetYMm() {
    return printOffsetYMm;
  }

  /** PDF/A-2b（長期保存用の PDF）にするか。 */
  public boolean pdfA() {
    return pdfA;
  }

  /** パスワードと制限。null なら暗号化しない。 */
  public PdfProtection protection() {
    return protection;
  }

  /** ページの中身を一時ファイルに置いて、メモリーを節約するか。 */
  public boolean lowMemory() {
    return lowMemory;
  }

  /** バーコードを揃えるラベルプリンタの解像度。0 なら揃えない。 */
  public int labelPrinterDpi() {
    return labelPrinterDpi;
  }

  /** PDF の題名。null なら帳票定義の title。 */
  public String title() {
    return title;
  }

  /** PDF の作成者。null なら書かない。 */
  public String author() {
    return author;
  }

  /** しおり（PDF の目次）を付けるか。 */
  public boolean bookmarks() {
    return bookmarks;
  }

  /** しおりの、印字データ1件ごとの題名にする項目（values の項目名）。null なら「N 件目」。 */
  public String bookmarkField() {
    return bookmarkField;
  }

  /** 帳票の後ろにつなぐ PDF（つなぐ順）。 */
  public List<AppendedPdf> appendedPdfs() {
    return appendedPdfs;
  }

  /** 描けない部品（描くときに見つけたエラー）が1つでもあれば、PDF を作らずに RenderException を投げるか。 */
  public boolean strict() {
    return strict;
  }

  /** 描くときに見つけた問題を受け取る関数。指定がなければ何もしない関数。 */
  public Consumer<RenderIssue> renderIssueListener() {
    return renderIssueListener;
  }

  /** 描画の記録を受け取る関数。指定がなければ null（記録しない）。 */
  public Consumer<RenderTrace> renderTraceListener() {
    return renderTraceListener;
  }

  /** 描画の記録に、印字データの値と描いた文字を含めるか。 */
  public boolean traceValues() {
    return traceValues;
  }

  /** RenderOptions を組み立てる。 */
  public static final class Builder {

    private int labelSkip;
    private boolean previewBackground;
    private double printOffsetXMm;
    private double printOffsetYMm;
    private boolean pdfA;
    private PdfProtection protection;
    private boolean lowMemory;
    private int labelPrinterDpi;
    private String title;
    private String author;
    private boolean bookmarks;
    private String bookmarkField;
    private final List<AppendedPdf> appendedPdfs = new ArrayList<>();
    private boolean strict;
    private Consumer<RenderIssue> renderIssueListener = issue -> {};
    private Consumer<RenderTrace> renderTraceListener;
    private boolean traceValues;

    private Builder() {}

    /** labelSheet の帳票で、1枚目の用紙の使用済みの面の数。その面を飛ばして並べる。 */
    public Builder labelSkip(int count) {
      this.labelSkip = count;
      return this;
    }

    /**
     * 印刷しない下地（background の print: false）も描く。
     * 印刷済みの用紙に重ねる帳票を、画面で位置合わせして確かめる PDF にする。
     */
    public Builder previewBackground(boolean enabled) {
      this.previewBackground = enabled;
      return this;
    }

    /**
     * 内容をずらす距離（mm）。プリンタごとの印字位置のずれを補正する。
     * 正の値で右・下へずらす。下地（background）は動かさない。
     */
    public Builder printOffsetMm(double xMm, double yMm) {
      this.printOffsetXMm = xMm;
      this.printOffsetYMm = yMm;
      return this;
    }

    /**
     * PDF/A-2b（長期保存用の PDF）にする。書体の埋め込み、色の基準（sRGB）、文書の情報（XMP）を
     * 規格どおりにそろえる。PDF/A は暗号化できないので、protection と一緒には指定できない。
     */
    public Builder pdfA(boolean enabled) {
      this.pdfA = enabled;
      return this;
    }

    /** パスワードを付け、印刷・複製・編集を制限する（AES 256 ビット）。 */
    public Builder protection(PdfProtection protection) {
      this.protection = protection;
      return this;
    }

    /**
     * ページの中身を一時ファイルに置き、メモリーを節約する。数千ページの PDF を作るときに使う。
     * 一時ファイルは PDF を書き終えると消える。
     */
    public Builder lowMemory(boolean enabled) {
      this.lowMemory = enabled;
      return this;
    }

    /**
     * ラベルプリンタの言語のデータ（{@link LabelPrinterData}）にする PDF を描くときに、そのプリンタの解像度を渡す。
     * バーコードの位置をプリンタのドットの格子に揃え、moduleMm がドットの整数倍なら、どの棒と空白も同じドットの数で
     * 印字されるようにする。揃えないと、棒の縁がドットの途中に来て、棒ごとに1ドット太ったり細ったりする。
     * 位置は最大で半ドット（203dpi で 0.0625mm）動く。0（既定）なら揃えない。
     */
    public Builder labelPrinterDpi(int dpi) {
      if (dpi != 0 && (dpi < PdfImages.MIN_DPI || dpi > PdfImages.MAX_DPI)) {
        throw new IllegalArgumentException("dpi は " + PdfImages.MIN_DPI + "〜" + PdfImages.MAX_DPI + " にしてください");
      }
      this.labelPrinterDpi = dpi;
      return this;
    }

    /** PDF の題名（文書のプロパティ）。省略すると帳票定義の title。 */
    public Builder title(String title) {
      this.title = title;
      return this;
    }

    /** PDF の作成者（文書のプロパティ）。 */
    public Builder author(String author) {
      this.author = author;
      return this;
    }

    /**
     * しおり（PDF の目次）を付ける。印字データ1件ごとに、その最初のページへのしおりを「N 件目」の題名で作る。
     * renderAll で複数の帳票をまとめるときは、帳票ごとのしおり（帳票定義の title）の下に並べる。
     */
    public Builder bookmarks(boolean enabled) {
      this.bookmarks = enabled;
      return this;
    }

    /**
     * しおりを付け、印字データ1件ごとの題名を values の項目の値にする（納品番号・得意先名など）。
     * 値がない件は「N 件目」にする。
     */
    public Builder bookmarkField(String field) {
      this.bookmarks = true;
      this.bookmarkField = Objects.requireNonNull(field, "field");
      return this;
    }

    /**
     * 帳票の後ろに、ほかの PDF（約款・図面など）のページをつなぐ。何度でも呼べて、呼んだ順につなぐ。
     * しおりを付けるときは title をしおりの題名にする。PDF/A と一緒に使うときは、つなぐ PDF も PDF/A-2b に
     * そろえる（ライブラリは中身を確かめない）。パスワードの付いた PDF はつなげない。
     */
    public Builder appendPdf(String title, byte[] pdf) {
      appendedPdfs.add(new AppendedPdf(Objects.requireNonNull(title, "title"), Objects.requireNonNull(pdf, "pdf").clone()));
      return this;
    }

    /**
     * 描けない部品や文字（バーコードにできない値、読めない画像、どの書体にもない文字など。描くときに見つけたエラー）が1つでもあれば、PDF を作らずに
     * {@link RenderException}（{@code issues()} で一覧）を投げる。出荷ラベルや伝票のように、誤った印刷物を出してはいけない
     * 発行に使う。指定しなければ、描けない部品の代わりに赤い印と理由を描いて PDF を作る（画面での確かめ用）。
     *
     * <p>出力先には何も書かない。renderEach では、書き出す前に全件を描いて確かめ、どれかの件が描けなければどの出力先も
     * 開かない（そのため描く手間は2回分かかる）。
     */
    public Builder strict(boolean enabled) {
      this.strict = enabled;
      return this;
    }

    /**
     * 描くときに見つけた問題（{@link RenderIssue}）を受け取る関数。見つけるたびに、描いているスレッドで呼ぶ。
     * 同じ件の同じ部品の同じ問題は1回だけ渡す。strict でも、RenderException を投げる前に渡す。
     *
     * <pre>{@code
     * List<RenderIssue> issues = new ArrayList<>();
     * byte[] pdf = renderer.render(definition, records, RenderOptions.builder().onRenderIssue(issues::add).build());
     * }</pre>
     */
    public Builder onRenderIssue(Consumer<RenderIssue> listener) {
      this.renderIssueListener = Objects.requireNonNull(listener, "listener");
      return this;
    }

    /**
     * どのページのどこに何を描いたかの記録（{@link RenderTrace}）を受け取る関数。帳票1つを描き終えるたびに呼ぶ
     * （renderEach では、分けた PDF ごとに呼ぶ）。帳票のテストに使う。strict で描けない部品があったときも、
     * RenderException を投げる前に渡す（strict の renderEach では、書き出す前に止まるので渡さない）。
     *
     * <p>既定では記録しない。印字データの値は {@link #traceValues} を指定しないと含めない。
     */
    public Builder onRenderTrace(Consumer<RenderTrace> listener) {
      this.renderTraceListener = Objects.requireNonNull(listener, "listener");
      return this;
    }

    /**
     * 描画の記録（{@link #onRenderTrace}）に、印字データの値と描いた文字を含める。得意先名や金額などの実データが
     * ログに残らないよう、試験用のデータで描くときだけ true にする。
     */
    public Builder traceValues(boolean enabled) {
      this.traceValues = enabled;
      return this;
    }

    /**
     * @throws IllegalStateException PDF/A と暗号化を一緒に指定したとき
     */
    public RenderOptions build() {
      if (pdfA && protection != null) {
        throw new IllegalStateException("PDF/A は暗号化できません（pdfA と protection は一緒に指定できません）");
      }
      if (labelSkip < 0) {
        throw new IllegalStateException("labelSkip は 0 以上にしてください");
      }
      return new RenderOptions(this);
    }
  }
}
