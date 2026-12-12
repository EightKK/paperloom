package dev.paperloom.print;

import dev.paperloom.print.ipp.IppClient;
import dev.paperloom.print.ipp.IppMessage;
import dev.paperloom.print.ipp.IppOperation;
import dev.paperloom.print.ipp.IppRequests;
import dev.paperloom.print.ipp.IppResults;
import java.util.Objects;
import java.util.Optional;

/**
 * IPP（RFC 8010・8011）で送るプリンタ。部数・両面・用紙などの指定を伝えられ、プリンタとジョブの状態を問い合わせられる。
 * IPP Everywhere・AirPrint・Mopria に対応した複合機とプリンタは、ほとんどがこれで送れる。
 *
 * <pre>{@code
 * IppPrinter printer = new IppPrinter(PrinterAddress.parse("ipp://192.168.1.20/ipp/print"), PrintSettings.DEFAULT);
 *
 * PrinterStatus status = printer.status();                  // 送る前に、受け付けているか・PDF を印刷できるかを見る
 * if (!status.acceptingJobs() || !status.supports(PrintDocument.FORMAT_PDF)) {
 *   // 利用者に知らせる
 * }
 *
 * PrintReceipt receipt = printer.print(PrintDocument.pdf(pdf), options);
 * int jobId = receipt.job().orElseThrow().id();
 * JobStatus job = printer.job(jobId);                       // 紙が出たかは、ジョブの状態を問い合わせて確かめる
 * while (!job.state().isFinished()) {
 *   Thread.sleep(2000);
 *   job = printer.job(jobId);
 * }
 * }</pre>
 *
 * <p>送るのは HTTP の POST（{@code ipps} では HTTPS）で、JVM のプロキシの設定は使わず、転送（3xx）にも従わない。
 * {@code ipps} では JVM がプリンタの証明書を確かめる。プリンタの証明書は自己署名のことが多いので、その証明書を
 * 信頼する SSLContext を {@link PrintSettings.Builder#sslContext} で渡す。認証（ユーザ名とパスワード）には対応しない。
 *
 * <p>IPP 2.0 で送り、対応しない古いプリンタには 1.1 で送り直す。1.1 で通ったことは、このオブジェクトが覚えておく。
 * 1つを複数のスレッドから同時に使える。
 */
public final class IppPrinter implements NetworkPrinter {

  private final PrinterAddress address;
  private final IppClient client;

  /**
   * 送り先を使う。ここでは通信しない。
   *
   * @param address IPP の送り先（{@link PrintProtocol#IPP}）
   * @param settings 接続の設定
   * @throws IllegalArgumentException 送り先が IPP でない
   */
  public IppPrinter(PrinterAddress address, PrintSettings settings) {
    if (Objects.requireNonNull(address, "address").protocol() != PrintProtocol.IPP) {
      throw new IllegalArgumentException("IPP の送り先ではありません：" + address);
    }
    this.address = address;
    this.client = new IppClient(address, Objects.requireNonNull(settings, "settings"));
  }

  @Override
  public PrinterAddress address() {
    return address;
  }

  /**
   * 文書を送って印刷させる（Print-Job）。プリンタがジョブを受け付けたところで戻る。
   *
   * <p>守れない指定があったとき、既定ではプリンタが無視するか近い値に替えて印刷し、その属性の名前を
   * {@link PrintReceipt#ignoredAttributes()} に返す。{@link PrintOptions.Builder#strict} では印刷せずに
   * {@link PrintException.Reason#UNSUPPORTED_OPTION} になる。
   *
   * @return ジョブの番号・状態の入った記録
   * @throws PrintException 送れなかった、またはプリンタが断った。{@link PrintException#documentSent()} が true なら、
   *     印刷されたかもしれない
   */
  @Override
  public PrintReceipt print(PrintDocument document, PrintOptions options) {
    Objects.requireNonNull(document);
    Objects.requireNonNull(options);
    IppMessage response = client.send(
        IppOperation.PRINT_JOB, IppRequests.printJob(address, document.format(), options), document.data());
    JobStatus job = IppResults.job(response, true, address.uri());
    return new PrintReceipt(address, Optional.of(job), IppResults.ignoredAttributes(response));
  }

  /**
   * プリンタの状態・理由・受け付けているか・機種・印刷できる形式を問い合わせる（Get-Printer-Attributes）。
   *
   * @throws PrintException 接続できない、応答を読めない、またはプリンタが断った
   */
  @Override
  public PrinterStatus status() {
    IppMessage response = client.send(
        IppOperation.GET_PRINTER_ATTRIBUTES, IppRequests.getPrinterAttributes(address, userName()), null);
    return IppResults.printer(response);
  }

  /**
   * ジョブの今の状態を問い合わせる（Get-Job-Attributes）。利用者の名前は既定（{@code paperloom}）で名乗る。
   *
   * @param jobId {@link JobStatus#id()}
   * @throws IllegalArgumentException ジョブの番号が 1 より小さい
   * @throws PrintException 接続できない、またはプリンタがそのジョブを知らない
   */
  public JobStatus job(int jobId) {
    return job(jobId, null);
  }

  /**
   * ジョブの今の状態を、利用者の名前を名乗って問い合わせる（Get-Job-Attributes）。ほかの利用者のジョブを見せない
   * プリンタには、印刷したとき（{@link PrintOptions.Builder#userName}）と同じ名前で問い合わせる。
   *
   * @param jobId {@link JobStatus#id()}
   * @param userName 名乗る利用者の名前。{@link PrintOptions.Builder#userName} と同じく整える。null か空なら既定
   * @throws IllegalArgumentException ジョブの番号が 1 より小さい
   * @throws PrintException 接続できない、またはプリンタがそのジョブを知らない
   */
  public JobStatus job(int jobId, String userName) {
    IppMessage response = client.send(IppOperation.GET_JOB_ATTRIBUTES,
        IppRequests.getJobAttributes(address, userName(userName), checkJobId(jobId)), null);
    JobStatus status = IppResults.job(response, false, address.uri());
    if (status.id() != jobId) {
      throw new PrintException(PrintException.Reason.INVALID_RESPONSE, false,
          "問い合わせたジョブ番号（" + jobId + "）と応答（" + status.id() + "）が一致しません：" + address.uri(), null);
    }
    return status;
  }

  /**
   * ジョブを取り消す（Cancel-Job）。利用者の名前は既定（{@code paperloom}）で名乗る。
   *
   * @param jobId {@link JobStatus#id()}
   * @throws IllegalArgumentException ジョブの番号が 1 より小さい
   * @throws PrintException 接続できない、またはもう取り消せない（印刷を終えた、など）
   */
  public void cancel(int jobId) {
    cancel(jobId, null);
  }

  /**
   * ジョブを、利用者の名前を名乗って取り消す（Cancel-Job）。CUPS など、ジョブを取り消せるのを印刷した利用者に限る
   * プリンタでは、印刷したとき（{@link PrintOptions.Builder#userName}）と同じ名前で取り消す（違う名前では
   * client-error-not-authorized で {@link PrintException.Reason#REJECTED} になる）。
   *
   * @param jobId {@link JobStatus#id()}
   * @param userName 名乗る利用者の名前。{@link PrintOptions.Builder#userName} と同じく整える。null か空なら既定
   * @throws IllegalArgumentException ジョブの番号が 1 より小さい
   * @throws PrintException 接続できない、またはもう取り消せない（印刷を終えた、など）
   */
  public void cancel(int jobId, String userName) {
    client.send(IppOperation.CANCEL_JOB, IppRequests.cancelJob(address, userName(userName), checkJobId(jobId)), null);
  }

  /** 印刷の指定のない操作で名乗る利用者の名前。印刷のときの既定と同じにして、プリンタの履歴でそろえる。 */
  private static String userName() {
    return PrintOptions.DEFAULT.userName();
  }

  /** 利用者の名前を、印刷のとき（PrintOptions）と同じく整える。null か空なら既定。 */
  private static String userName(String name) {
    return PrintOptions.builder().userName(name).build().userName();
  }

  /** IPP のジョブの番号は 1 から（RFC 8011 5.3.2）。 */
  private static int checkJobId(int jobId) {
    if (jobId < 1) {
      throw new IllegalArgumentException("ジョブの番号は 1 以上です：" + jobId);
    }
    return jobId;
  }
}
