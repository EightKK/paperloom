package dev.paperloom.pdf.barcode;

/**
 * 符号化したバーコードを、期待値（test/parity の bwip-js の出力など）と比べられる文字列にする（テストと LibraryCheck で使う）。
 */
public final class BarcodeTexts {

  private BarcodeTexts() {}

  /** 1次元バーコードのモジュールを "1"（バー）と "0"（スペース）の文字列にする。 */
  public static String bars(Barcode barcode) {
    StringBuilder text = new StringBuilder();
    for (boolean bar : barcode.modules()[0]) {
      text.append(bar ? '1' : '0');
    }
    return text.toString();
  }

  /** 行×列のモジュールを、行を "/" で区切った "1"・"0" の文字列にする。 */
  public static String modules(Barcode barcode) {
    StringBuilder text = new StringBuilder();
    for (boolean[] row : barcode.modules()) {
      for (boolean module : row) {
        text.append(module ? '1' : '0');
      }
      text.append('/');
    }
    return text.toString();
  }

  /** 4状態のバーを "F"（上下）・"A"（上）・"D"（下）・"T"（中央）の文字列にする。 */
  public static String states(Barcode barcode) {
    StringBuilder text = new StringBuilder();
    for (Barcode.FourState state : barcode.states()) {
      text.append(state.name().charAt(0));
    }
    return text.toString();
  }
}
