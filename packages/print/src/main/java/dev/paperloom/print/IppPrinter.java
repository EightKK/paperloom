package dev.paperloom.print;

/** 骨組み。実装は後から入れる。 */
public final class IppPrinter implements NetworkPrinter {

  private final PrinterAddress address;
  private final PrintSettings settings;

  public IppPrinter(PrinterAddress address, PrintSettings settings) {
    this.address = address;
    this.settings = settings;
  }

  @Override
  public PrinterAddress address() {
    return address;
  }

  @Override
  public PrintReceipt print(PrintDocument document, PrintOptions options) {
    throw new UnsupportedOperationException();
  }

  @Override
  public PrinterStatus status() {
    throw new UnsupportedOperationException();
  }

  /**
   * ジョブの今の状態を問い合わせる（Get-Job-Attributes）。
   *
   * @param jobId {@link JobStatus#id()}
   * @throws PrintException 接続できない、またはプリンタがそのジョブを知らない
   */
  public JobStatus job(int jobId) {
    throw new UnsupportedOperationException();
  }

  /**
   * ジョブを取り消す（Cancel-Job）。
   *
   * @throws PrintException 接続できない、またはもう取り消せない（印刷を終えた、など）
   */
  public void cancel(int jobId) {
    throw new UnsupportedOperationException();
  }
}
