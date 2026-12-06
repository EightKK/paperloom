package dev.paperloom.pdf.barcode;

/**
 * 値をバーコードにできないとき（使えない文字、桁数やチェックディジットの誤りなど）の例外。
 */
public final class BarcodeException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public BarcodeException(String message) {
    super(message);
  }
}
