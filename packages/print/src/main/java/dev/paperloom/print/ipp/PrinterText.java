package dev.paperloom.print.ipp;

import java.util.List;

/**
 * プリンタから届いた文字列を、ライブラリの外（例外のメッセージ・{@code PrinterStatus}・{@code JobStatus}・
 * {@code PrintReceipt}）へ出す前に整える。
 *
 * <p>プリンタの応答は信頼できない（平文の ipp:// では、経路の途中でも書き換えられる）。値は 1 つで 64 KiB まであり、
 * 改行や端末の制御（ESC）を含められるので、そのままではログに偽の行を足したり、端末の表示を書き換えたりできる。
 * そこで、制御文字を空白に替え、長さを切る。
 */
public final class PrinterText {

  /** 1 つの値の長さの上限（文字数）。IPP の text・name・keyword の上限（RFC 8011 5.1。255 オクテット）に合わせる。 */
  static final int MAX_LENGTH = 255;

  private PrinterText() {}

  /** 制御文字（ISO の制御文字。改行・ESC など）を空白に替え、{@link #MAX_LENGTH} 文字までにする。 */
  static String clean(String text) {
    return replaceControls(text, MAX_LENGTH);
  }

  /**
   * 制御文字を空白に替え、maxLength 文字（コードポイント）までにする。送り先の URI やジョブの名前のように、
   * 利用側から受け取った文字列をログや LPR の命令に書く前にも使う。
   */
  public static String replaceControls(String text, int maxLength) {
    return text.codePoints()
        .limit(maxLength)
        .map(codePoint -> Character.isISOControl(codePoint) ? ' ' : codePoint)
        .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
        .toString();
  }

  /** 値のそれぞれを {@link #clean(String)} する。 */
  static List<String> clean(List<String> texts) {
    return texts.stream().map(PrinterText::clean).toList();
  }
}
