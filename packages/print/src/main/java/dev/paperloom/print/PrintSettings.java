package dev.paperloom.print;

import java.time.Duration;
import java.util.Optional;
import javax.net.ssl.SSLContext;

/**
 * プリンタとの接続の設定（待ち時間と TLS）。プリンタやネットワークごとに変える値で、印刷1回ごとの指定
 * （{@link PrintOptions}）とは分ける。
 *
 * <pre>{@code
 * PrintSettings settings = PrintSettings.builder()
 *     .connectTimeout(Duration.ofSeconds(3))
 *     .responseTimeout(Duration.ofSeconds(60))
 *     .build();
 * }</pre>
 */
public final class PrintSettings {

  /** 電源が入っていないプリンタを早く見分けたいので、接続は短く待つ。 */
  private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(5);

  /** プリンタは文書を受け取り終えてから応答する。大きな文書と遅い機種を見込んで長めに待つ。 */
  private static final Duration DEFAULT_RESPONSE_TIMEOUT = Duration.ofSeconds(30);

  /** Raw で送り終えた後、プリンタが接続を閉じるのを待つ時間。閉じない機種で印刷のたびに長く待たないようにする。 */
  private static final Duration DEFAULT_CLOSE_WAIT = Duration.ofSeconds(5);

  /**
   * 待ち時間の上限（約 10 年）。これより長い時間は、この長さとして扱う。待ち時間は期限の計算（ナノ秒）や HTTP
   * クライアントに渡すので、{@code ChronoUnit.FOREVER} のような長すぎる値では桁があふれる。「事実上待ち続ける」
   * という意味はこの長さで変わらないので、断らずに切り詰める。
   */
  static final Duration MAX_TIMEOUT = Duration.ofDays(3650);

  /** 既定の設定。 */
  public static final PrintSettings DEFAULT = builder().build();

  private final Duration connectTimeout;
  private final Duration responseTimeout;
  private final Duration closeWait;
  private final SSLContext sslContext;

  private PrintSettings(Builder builder) {
    this.connectTimeout = builder.connectTimeout;
    this.responseTimeout = builder.responseTimeout;
    this.closeWait = builder.closeWait;
    this.sslContext = builder.sslContext;
  }

  public static Builder builder() {
    return new Builder();
  }

  /** 接続できるまで待つ時間。 */
  public Duration connectTimeout() {
    return connectTimeout;
  }

  /** プリンタの応答（IPP の応答、LPR の確認）を待つ時間。数え方は {@link Builder#responseTimeout} を参照。 */
  public Duration responseTimeout() {
    return responseTimeout;
  }

  /** Raw で送り終えた後、プリンタが接続を閉じるのを待つ時間。 */
  public Duration closeWait() {
    return closeWait;
  }

  /** ipps でつなぐときの TLS の設定。空なら Java の既定。 */
  public Optional<SSLContext> sslContext() {
    return Optional.ofNullable(sslContext);
  }

  /** PrintSettings を組み立てる。 */
  public static final class Builder {

    private Duration connectTimeout = DEFAULT_CONNECT_TIMEOUT;
    private Duration responseTimeout = DEFAULT_RESPONSE_TIMEOUT;
    private Duration closeWait = DEFAULT_CLOSE_WAIT;
    private SSLContext sslContext;

    private Builder() {}

    /** 接続できるまで待つ時間。既定は 5 秒。約 10 年より長い時間は約 10 年として扱う（ほかの待ち時間も同じ）。 */
    public Builder connectTimeout(Duration timeout) {
      this.connectTimeout = positive(timeout, "connectTimeout");
      return this;
    }

    /**
     * プリンタの応答を待つ時間。既定は 30 秒。
     *
     * <p>IPP では、文書を送り始めてから応答が届くまでの時間で、文書を送る時間を含む（接続の時間は含まない）。大きな文書を遅い回線で送るときは
     * 長くする。Raw と LPR では、プリンタが受け取りを止めてから（1バイトも進まなくなってから）と、確認を待つ時間で、
     * 送り続けているあいだは時間切れにならない。
     */
    public Builder responseTimeout(Duration timeout) {
      this.responseTimeout = positive(timeout, "responseTimeout");
      return this;
    }

    /**
     * Raw で送り終えた後、プリンタが接続を閉じるのを待つ時間。既定は 5 秒。時間内に閉じなくても、送信は成功とする
     * （送り終えているため）。
     */
    public Builder closeWait(Duration wait) {
      this.closeWait = positive(wait, "closeWait");
      return this;
    }

    /**
     * ipps でつなぐときの TLS の設定。プリンタの証明書は自己署名のことが多いので、その証明書を信頼する
     * SSLContext を渡す。
     */
    public Builder sslContext(SSLContext context) {
      this.sslContext = context;
      return this;
    }

    public PrintSettings build() {
      return new PrintSettings(this);
    }

    /** 0 より長い時間か確かめ、上限（{@link #MAX_TIMEOUT}）より長ければ上限にする。 */
    private static Duration positive(Duration duration, String name) {
      if (duration == null || duration.isZero() || duration.isNegative()) {
        throw new IllegalArgumentException(name + " は 0 より長い時間にしてください：" + duration);
      }
      return duration.compareTo(MAX_TIMEOUT) > 0 ? MAX_TIMEOUT : duration;
    }
  }
}
