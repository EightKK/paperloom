package dev.paperloom.print.ipp;

import dev.paperloom.print.JobState;
import dev.paperloom.print.JobStatus;
import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintException.Reason;
import dev.paperloom.print.PrinterState;
import dev.paperloom.print.PrinterStatus;
import java.util.List;
import java.util.Optional;

/**
 * 成功の応答を、ライブラリの結果（{@link JobStatus}・{@link PrinterStatus}）に直す（RFC 8011 5.3・5.4）。
 * プリンタから届いた文字列は、{@link PrinterText} で整えてから結果に入れる。
 */
public final class IppResults {

  /** 理由の「理由なし」。呼び出し側が理由の有無を空かどうかで見られるよう、結果には入れない。 */
  private static final String NO_REASON = "none";

  private IppResults() {}

  /**
   * ジョブの属性のグループから、ジョブの番号・状態・理由。
   *
   * @param documentSent ジョブの番号がないときの例外に付ける値。Print-Job の応答ならジョブができているかもしれないので true
   * @param printerUri 説明に書く送り先
   * @throws PrintException ジョブの番号がないか 1 より小さい（{@link Reason#INVALID_RESPONSE}）
   */
  public static JobStatus job(IppMessage response, boolean documentSent, String printerUri) {
    int id = jobAttribute(response, "job-id")
        .flatMap(IppAttribute::firstInteger)
        .orElseThrow(() -> new PrintException(Reason.INVALID_RESPONSE, documentSent,
            "プリンタの応答にジョブの番号（job-id）がありません：" + printerUri, null));
    // ジョブの番号は 1 から（RFC 8011 5.3.2）。0 以下を返すと、問い合わせ（IppPrinter.job）に使えないので、
    // 受け付けた記録にせず、読めない応答として伝える。
    if (id < 1) {
      throw new PrintException(Reason.INVALID_RESPONSE, documentSent,
          "プリンタの応答のジョブの番号（job-id）が 1 より小さい値です（" + id + "）：" + printerUri, null);
    }
    // 成功の応答でジョブの状態がない・知らない値なのは、受け付けた直後で状態を返さない機種がある（RFC 8011 では
    // Print-Job の応答に必須だが守らない機種がある）ため。受け付けたことは確かなので、印刷を待っているとみなす。
    // 呼び出し側は job() で問い合わせ直せる。
    JobState state = jobAttribute(response, "job-state")
        .flatMap(IppAttribute::firstInteger)
        .flatMap(JobState::ofCode)
        .orElse(JobState.PENDING);
    List<String> reasons = reasons(jobAttribute(response, "job-state-reasons"));
    return new JobStatus(id, state, reasons);
  }

  /** プリンタが無視したか近い値に替えた指定。成功の応答の unsupported のグループにある属性の名前。 */
  public static List<String> ignoredAttributes(IppMessage response) {
    return PrinterText.clean(response.names(IppTag.UNSUPPORTED_ATTRIBUTES));
  }

  /** プリンタの属性のグループから、プリンタの状態。分からない項目は、PrinterStatus に書いた既定の値にする。 */
  public static PrinterStatus printer(IppMessage response) {
    PrinterState state = printerAttribute(response, "printer-state")
        .flatMap(IppAttribute::firstInteger)
        .flatMap(PrinterState::ofCode)
        .orElse(PrinterState.UNKNOWN);
    List<String> reasons = reasons(printerAttribute(response, "printer-state-reasons"));
    // 受け付けているかを返さない機種でも、問い合わせに答えているので受け付けているとみなす（PrinterStatus の既定）。
    boolean accepting = printerAttribute(response, "printer-is-accepting-jobs")
        .flatMap(IppAttribute::firstBoolean)
        .orElse(true);
    String makeAndModel = printerAttribute(response, "printer-make-and-model")
        .flatMap(IppAttribute::firstText)
        .map(PrinterText::clean)
        .orElse("");
    List<String> formats = printerAttribute(response, "document-format-supported")
        .map(IppAttribute::texts)
        .map(PrinterText::clean)
        .orElse(List.of());
    return new PrinterStatus(state, reasons, accepting, makeAndModel, formats);
  }

  private static Optional<IppAttribute> jobAttribute(IppMessage response, String name) {
    return response.attribute(IppTag.JOB_ATTRIBUTES, name);
  }

  private static Optional<IppAttribute> printerAttribute(IppMessage response, String name) {
    return response.attribute(IppTag.PRINTER_ATTRIBUTES, name);
  }

  private static List<String> reasons(Optional<IppAttribute> attribute) {
    return attribute.map(IppAttribute::texts)
        .orElse(List.of())
        .stream()
        .filter(reason -> !reason.equals(NO_REASON))
        .map(PrinterText::clean)
        .toList();
  }
}
