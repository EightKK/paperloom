package dev.paperloom.print;

/**
 * プリンタへ送れなかった、またはプリンタが印刷を断った。
 *
 * <p>ネットワークとプリンタの都合で起きるので、呼び出し側は理由（{@link #reason()}）を見て、送り直すか、
 * 利用者に知らせるかを決める。{@link #documentSent()} が true のときは、印刷されたかもしれないので、
 * そのまま送り直すと二重に出るおそれがある（ラベルや伝票では、プリンタを確かめてから再発行する）。
 *
 * <p>メッセージに入れるプリンタの説明（IPP の status-message）や属性の名前は、制御文字（改行・ESC など）を空白に替え、
 * 1 つの値を 255 文字までに切ってある（ログや端末を書き換えられないように）。
 */
public final class PrintException extends RuntimeException {

  /** 失敗の理由。 */
  public enum Reason {
    /** 接続できない（電源が入っていない、アドレスやポートの誤り、経路がない）。 */
    UNREACHABLE,
    /** 時間内に応答がない。 */
    TIMEOUT,
    /** 通信の途中で接続が切れた。 */
    CONNECTION_LOST,
    /** プリンタが一時的に受け付けない（混んでいる、受け付けを止めている）。時間をおけば送れる見込みがある。 */
    BUSY,
    /** プリンタが要求を断った（パスやキューの誤り、権限がない、など）。同じ要求を送り直しても通らない。 */
    REJECTED,
    /** プリンタがその文書の形式を印刷できない。 */
    UNSUPPORTED_FORMAT,
    /** 印刷の指定を、その送り方では伝えられない。または strict でプリンタが指定を守れない。 */
    UNSUPPORTED_OPTION,
    /** 応答を読めない（その送り方のプリンタではないポートにつないだ、など）。 */
    INVALID_RESPONSE
  }

  private static final long serialVersionUID = 1L;
  private final Reason reason;
  private final boolean documentSent;

  /**
   * @param reason 理由
   * @param documentSent 印刷されたかもしれない失敗か（{@link #documentSent()} の決まりに従う）
   * @param message 利用者や運用の担当者が読む説明（日本語）
   * @param cause もとの例外。なければ null
   */
  public PrintException(Reason reason, boolean documentSent, String message, Throwable cause) {
    super(message, cause);
    this.reason = reason;
    this.documentSent = documentSent;
  }

  /** 文書を送る前の失敗。 */
  public PrintException(Reason reason, String message) {
    this(reason, false, message, null);
  }

  /** 理由。 */
  public Reason reason() {
    return reason;
  }

  /**
   * 印刷されたかもしれない失敗か。
   *
   * <p>true なら、プリンタが文書の全部か一部を受け取ったかもしれず、印刷されたかもしれない（そのまま送り直すと
   * 二重に出るおそれがある）。
   *
   * <p>false なら、文書は印刷されていない。文書を送る前の失敗か、プリンタが要求を処理せずに断った失敗（IPP の失敗の
   * 状態、認証やパスの誤りの HTTP の状態など）で、後者では文書のバイト列はプリンタに届いているかもしれない。
   * ただし IPP の Print-Job が失敗の状態で返っても、応答にジョブの番号があるとき（ジョブはできている）と、
   * server-error-job-canceled（送っている途中で取り消された）のときは、印刷されたかもしれないので true になる。
   */
  public boolean documentSent() {
    return documentSent;
  }
}
