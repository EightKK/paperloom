package dev.paperloom.print.ipp;

/** このライブラリが使う IPP の操作の番号（RFC 8011 5.4.15）。 */
public final class IppOperation {

  /** 文書を送って印刷させる。 */
  public static final int PRINT_JOB = 0x0002;

  /** ジョブを取り消す。 */
  public static final int CANCEL_JOB = 0x0008;

  /** ジョブの状態を問い合わせる。 */
  public static final int GET_JOB_ATTRIBUTES = 0x0009;

  /** プリンタの状態を問い合わせる。 */
  public static final int GET_PRINTER_ATTRIBUTES = 0x000B;

  private IppOperation() {}
}
