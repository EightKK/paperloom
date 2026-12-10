package dev.paperloom.print;

import java.util.List;
import java.util.Optional;

/**
 * プリンタが文書を受け取った記録。
 *
 * <p>プリンタから届いた文字列（IPP の値）は信頼できないので、
 * 制御文字（改行・ESC など）を空白に替え、1 つの値を 255 文字までに切ってある。
 *
 * @param printer 送り先
 * @param job プリンタが受け取ったジョブ。IPP だけで得られる（Raw と LPR では空）
 * @param ignoredAttributes プリンタが守れずに無視した、または近い値に替えた指定（IPP の属性の名前。{@code sides}・
 *     {@code media-col} など）。空なら、指定はすべて受け入れられた
 */
public record PrintReceipt(PrinterAddress printer, Optional<JobStatus> job, List<String> ignoredAttributes) {

  public PrintReceipt {
    ignoredAttributes = List.copyOf(ignoredAttributes);
  }

  /** ジョブの番号のない送り方（Raw・LPR）の記録。 */
  static PrintReceipt sent(PrinterAddress printer) {
    return new PrintReceipt(printer, Optional.empty(), List.of());
  }
}
