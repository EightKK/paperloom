package dev.paperloom.print;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;

/**
 * 印刷の指定（部数・両面・用紙・給紙口など）。指定しなかった項目はプリンタへ送らず、プリンタの既定に従う。
 *
 * <pre>{@code
 * PrintOptions options = PrintOptions.builder()
 *     .copies(2)
 *     .sides(PrintOptions.Sides.TWO_SIDED_LONG_EDGE)
 *     .mediaSizeMm(210, 297)                       // A4
 *     .mediaSource("tray-2")
 *     .scaling(PrintOptions.Scaling.ACTUAL_SIZE)   // 拡大・縮小させない（帳票の mm のまま出す）
 *     .jobName("納品書 D-2026-0012")
 *     .build();
 * }</pre>
 *
 * <p>指定を伝えられるかは、送り方で決まる。伝えられない指定を付けて送ると、黙って捨てずに
 * {@link PrintException}（{@link PrintException.Reason#UNSUPPORTED_OPTION}）にする（誤った枚数や片面で出さないため）。
 *
 * <table>
 *   <caption>送り方ごとの、伝えられる指定</caption>
 *   <tr><th>指定</th><th>IPP</th><th>LPR</th><th>Raw</th></tr>
 *   <tr><td>jobName・userName</td><td>○</td><td>○</td><td>－（付けても送らない）</td></tr>
 *   <tr><td>copies</td><td>○</td><td>○</td><td>×</td></tr>
 *   <tr><td>sides・colorMode・scaling・mediaName・mediaSizeMm・mediaSource</td><td>○</td><td>×</td><td>×</td></tr>
 * </table>
 */
public final class PrintOptions {

  /** 両面。 */
  public enum Sides {
    /** 片面。 */
    ONE_SIDED("one-sided"),
    /** 両面（長辺とじ。縦置きの文書を左右に開く）。 */
    TWO_SIDED_LONG_EDGE("two-sided-long-edge"),
    /** 両面（短辺とじ。縦置きの文書を上下に開く）。 */
    TWO_SIDED_SHORT_EDGE("two-sided-short-edge");

    private final String keyword;

    Sides(String keyword) {
      this.keyword = keyword;
    }

    /** IPP の sides の値。 */
    public String keyword() {
      return keyword;
    }
  }

  /** 色。 */
  public enum ColorMode {
    /** 文書に合わせてプリンタが決める。 */
    AUTO("auto"),
    /** カラー。 */
    COLOR("color"),
    /** 白黒（灰色を含む）。 */
    MONOCHROME("monochrome");

    private final String keyword;

    ColorMode(String keyword) {
      this.keyword = keyword;
    }

    /** IPP の print-color-mode の値。 */
    public String keyword() {
      return keyword;
    }
  }

  /** 用紙に対する文書の拡大・縮小。 */
  public enum Scaling {
    /** 拡大も縮小もしない。帳票とラベルは、定義した mm のまま出すためにこれを使う。 */
    ACTUAL_SIZE("none"),
    /** 用紙に収まるように縮める・広げる。 */
    FIT("fit"),
    /** 文書が用紙より大きいときだけ収める、などをプリンタが決める。 */
    AUTO("auto");

    private final String keyword;

    Scaling(String keyword) {
      this.keyword = keyword;
    }

    /** IPP の print-scaling の値。 */
    public String keyword() {
      return keyword;
    }
  }

  /** 用紙の大きさ（mm）。 */
  public record MediaSize(double widthMm, double heightMm) {}

  /** 何も指定しない（すべてプリンタの既定）。 */
  public static final PrintOptions DEFAULT = builder().build();

  /** 指定のないときに、プリンタの履歴に出るジョブの名前と利用者の名前。 */
  static final String DEFAULT_JOB_NAME = "Paperloom";

  static final String DEFAULT_USER_NAME = "paperloom";

  /** 部数の上限。LPR では部数だけ行を繰り返すので、誤った値で送る内容が膨らまないようにする。 */
  private static final int MAX_COPIES = 999;

  /** 用紙の1辺の上限（mm）。ロール紙の長尺を含めても、これを超える値は単位の誤りとみなす。 */
  private static final double MAX_MEDIA_MM = 10_000;

  /**
   * IPP で送る用紙の大きさの単位（1/100 mm の整数。PWG 5100.7）。1 以上でなければならないので、丸めて 0 になる
   * 大きさは受け付けない。
   */
  private static final double MEDIA_UNITS_PER_MM = 100;

  /**
   * 用紙の名前と給紙口に使える文字。IPP の keyword（英小文字・数字・- _ .。RFC 8011 5.1.4）に、プリンタ独自の名前の
   * 大文字を足したもの。keyword の形の値は keyword で、大文字を含む値は name でプリンタに送る。
   */
  private static final Pattern KEYWORD = Pattern.compile("[A-Za-z0-9._-]{1,255}");

  private final int copies;
  private final Sides sides;
  private final ColorMode colorMode;
  private final Scaling scaling;
  private final String mediaName;
  private final MediaSize mediaSize;
  private final String mediaSource;
  private final String jobName;
  private final String userName;
  private final boolean strict;

  private PrintOptions(Builder builder) {
    this.copies = builder.copies;
    this.sides = builder.sides;
    this.colorMode = builder.colorMode;
    this.scaling = builder.scaling;
    this.mediaName = builder.mediaName;
    this.mediaSize = builder.mediaSize;
    this.mediaSource = builder.mediaSource;
    this.jobName = builder.jobName;
    this.userName = builder.userName;
    this.strict = builder.strict;
  }

  public static Builder builder() {
    return new Builder();
  }

  /** 部数。 */
  public OptionalInt copies() {
    return copies == 0 ? OptionalInt.empty() : OptionalInt.of(copies);
  }

  /** 両面。 */
  public Optional<Sides> sides() {
    return Optional.ofNullable(sides);
  }

  /** 色。 */
  public Optional<ColorMode> colorMode() {
    return Optional.ofNullable(colorMode);
  }

  /** 拡大・縮小。 */
  public Optional<Scaling> scaling() {
    return Optional.ofNullable(scaling);
  }

  /** 用紙の名前（{@code iso_a4_210x297mm} など）。 */
  public Optional<String> mediaName() {
    return Optional.ofNullable(mediaName);
  }

  /** 用紙の大きさ。 */
  public Optional<MediaSize> mediaSize() {
    return Optional.ofNullable(mediaSize);
  }

  /** 給紙口（{@code tray-1} など）。 */
  public Optional<String> mediaSource() {
    return Optional.ofNullable(mediaSource);
  }

  /** プリンタの履歴に出るジョブの名前。 */
  public String jobName() {
    return jobName;
  }

  /** プリンタの履歴に出る利用者の名前。 */
  public String userName() {
    return userName;
  }

  /** 指定を守れないプリンタでは印刷しないか。 */
  public boolean strict() {
    return strict;
  }

  /**
   * 指定した印刷の項目の名前（Builder のメソッドの名前。jobName・userName・strict は含まない）。
   * 指定を伝えられない送り方が、伝えられない項目を見つけて断るのに使う。
   */
  public List<String> specified() {
    List<String> names = new ArrayList<>();
    addIf(names, copies != 0, "copies");
    addIf(names, sides != null, "sides");
    addIf(names, colorMode != null, "colorMode");
    addIf(names, scaling != null, "scaling");
    addIf(names, mediaName != null, "mediaName");
    addIf(names, mediaSize != null, "mediaSizeMm");
    addIf(names, mediaSource != null, "mediaSource");
    return List.copyOf(names);
  }

  private static void addIf(List<String> names, boolean specified, String name) {
    if (specified) {
      names.add(name);
    }
  }

  /** PrintOptions を組み立てる。 */
  public static final class Builder {

    private int copies;
    private Sides sides;
    private ColorMode colorMode;
    private Scaling scaling;
    private String mediaName;
    private MediaSize mediaSize;
    private String mediaSource;
    private String jobName = DEFAULT_JOB_NAME;
    private String userName = DEFAULT_USER_NAME;
    private boolean strict;

    private Builder() {}

    /** 部数（1〜999）。 */
    public Builder copies(int copies) {
      if (copies < 1 || copies > MAX_COPIES) {
        throw new IllegalArgumentException("部数は 1〜" + MAX_COPIES + " です：" + copies);
      }
      this.copies = copies;
      return this;
    }

    /** 両面。 */
    public Builder sides(Sides sides) {
      this.sides = sides;
      return this;
    }

    /** 色。 */
    public Builder colorMode(ColorMode colorMode) {
      this.colorMode = colorMode;
      return this;
    }

    /** 拡大・縮小。 */
    public Builder scaling(Scaling scaling) {
      this.scaling = scaling;
      return this;
    }

    /**
     * 用紙を、プリンタが知っている名前（PWG 5101.1 の {@code iso_a4_210x297mm}・{@code jis_b5_182x257mm} など）で選ぶ。
     * 大きさ（{@link #mediaSizeMm}）・給紙口（{@link #mediaSource}）とは一緒に指定できない（IPP では名前と、
     * 大きさ・給紙口の組を同時に送れないため）。
     */
    public Builder mediaName(String name) {
      this.mediaName = keyword(name, "用紙の名前");
      return this;
    }

    /**
     * 用紙を大きさ（mm）で選ぶ。ラベルのように、名前のない大きさにも使える。0.005 mm 以上 10,000 mm 以下
     * （IPP では 1/100 mm に丸めて送るので、それより小さい値は 0 になってしまう）。
     */
    public Builder mediaSizeMm(double widthMm, double heightMm) {
      if (!isMediaLength(widthMm) || !isMediaLength(heightMm)) {
        throw new IllegalArgumentException("用紙の大きさ（mm）が誤っています：" + widthMm + " × " + heightMm);
      }
      this.mediaSize = new MediaSize(widthMm, heightMm);
      return this;
    }

    /** 給紙口を、プリンタが知っている名前（{@code tray-1}・{@code by-pass-tray}・{@code auto} など）で選ぶ。 */
    public Builder mediaSource(String source) {
      this.mediaSource = keyword(source, "給紙口");
      return this;
    }

    /** プリンタの履歴に出るジョブの名前。省くと「Paperloom」。 */
    public Builder jobName(String name) {
      this.jobName = label(name, DEFAULT_JOB_NAME);
      return this;
    }

    /** プリンタの履歴に出る利用者の名前。省くと「paperloom」。 */
    public Builder userName(String name) {
      this.userName = label(name, DEFAULT_USER_NAME);
      return this;
    }

    /**
     * true にすると、指定を1つでも守れないプリンタでは印刷しない（IPP の ipp-attribute-fidelity）。
     * 既定（false）では、守れない指定をプリンタが無視または近い値に替えて印刷し、どれを無視したかを
     * {@link PrintReceipt#ignoredAttributes()} で返す。
     */
    public Builder strict(boolean strict) {
      this.strict = strict;
      return this;
    }

    public PrintOptions build() {
      if (mediaName != null && (mediaSize != null || mediaSource != null)) {
        throw new IllegalArgumentException("用紙の名前（mediaName）は、大きさ（mediaSizeMm）・給紙口（mediaSource）と一緒に指定できません");
      }
      return new PrintOptions(this);
    }

    private static boolean isMediaLength(double mm) {
      return mm > 0 && mm <= MAX_MEDIA_MM && Math.round(mm * MEDIA_UNITS_PER_MM) >= 1;
    }

    private static String keyword(String value, String label) {
      if (value == null || !KEYWORD.matcher(value).matches()) {
        throw new IllegalArgumentException(label + "は英数字と . _ - で書いてください：" + value);
      }
      return value;
    }

    /**
     * 名前の制御文字（改行など）を空白に替える。名前は業務のデータから作ることが多く、LPR では制御ファイルの行に
     * そのまま書くので、改行で別の命令を足されないようにする。
     */
    private static String label(String value, String fallback) {
      if (value == null) {
        return fallback;
      }
      String cleaned = value.codePoints()
          .map(codePoint -> Character.isISOControl(codePoint) ? ' ' : codePoint)
          .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
          .toString()
          .strip();
      return cleaned.isEmpty() ? fallback : cleaned;
    }
  }
}
