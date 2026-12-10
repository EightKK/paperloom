package dev.paperloom.print;

import java.util.List;

/**
 * プリンタの今の状態。
 *
 * <p>プリンタから届いた文字列（IPP の値）は信頼できないので、
 * 制御文字（改行・ESC など）を空白に替え、1 つの値を 255 文字までに切ってある。
 *
 * @param state 状態。Raw と LPR では {@link PrinterState#UNKNOWN}
 * @param stateReasons 状態の理由（IPP の printer-state-reasons の値。{@code media-empty-error}・{@code toner-low-warning}
 *     など。「理由なし」の {@code none} は含まない）
 * @param acceptingJobs 印刷を受け付けているか。分からない送り方では true
 * @param makeAndModel メーカーと機種。分からなければ空の文字列
 * @param documentFormats 印刷できる文書の形式（MIME タイプ）。分からなければ空
 */
public record PrinterStatus(
    PrinterState state,
    List<String> stateReasons,
    boolean acceptingJobs,
    String makeAndModel,
    List<String> documentFormats) {

  public PrinterStatus {
    stateReasons = List.copyOf(stateReasons);
    documentFormats = List.copyOf(documentFormats);
  }

  /** 状態を問い合わせられない送り方で、接続できたときの状態。 */
  static PrinterStatus reachable() {
    return new PrinterStatus(PrinterState.UNKNOWN, List.of(), true, "", List.of());
  }

  /** その形式を印刷できるとプリンタが答えたか。印刷できる形式が分からないときは false。 */
  public boolean supports(String format) {
    return documentFormats.stream().anyMatch(supported -> supported.equalsIgnoreCase(format));
  }
}
