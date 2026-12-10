package dev.paperloom.print;

/** 骨組み。実装は後から入れる。 */
public final class RawPrinter implements NetworkPrinter {

  private final PrinterAddress address;
  private final PrintSettings settings;

  public RawPrinter(PrinterAddress address, PrintSettings settings) {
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
}
