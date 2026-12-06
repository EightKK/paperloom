package dev.paperloom.pdf.barcode;

/**
 * EAN-13（JAN コード）・UPC-A・EAN-8（JAN 短縮）。チェックディジットがなければ付け、あれば確かめる。
 * 右端のガードバーの後ろに、スペースを1モジュール置く（bwip-js と同じ）。
 */
final class Ean13 {

  /** 左半分の奇数パリティ（L）。偶数パリティ（G）と右半分（R）はここから作る。 */
  private static final String[] L_CODES = {
    "0001101", "0011001", "0010011", "0111101", "0100011",
    "0110001", "0101111", "0111011", "0110111", "0001011"
  };
  /** 先頭の桁ごとの、左半分6桁のパリティの並び。 */
  private static final String[] PARITIES = {
    "LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL"
  };

  private Ean13() {}

  static Barcode encode(String value) {
    return encode13(withCheckDigit(value, 12, "EAN-13"));
  }

  /** UPC-A。11桁か12桁。先頭に 0 を付けた EAN-13 と同じバーになる。 */
  static Barcode encodeUpcA(String value) {
    return encode13("0" + withCheckDigit(value, 11, "UPC-A"));
  }

  /**
   * EAN-8（JAN 短縮）。7桁ならチェックディジットを付け、8桁ならチェックディジットを確かめる。
   * 左右4桁ずつで、左は奇数パリティ（L）だけを使う。
   */
  static Barcode encodeEan8(String value) {
    String digits = withCheckDigit(value, 7, "EAN-8");
    BarBuilder builder = new BarBuilder().modules("101");
    for (int index = 0; index < 4; index++) {
      builder.modules(L_CODES[digits.charAt(index) - '0']);
    }
    builder.modules("01010");
    for (int index = 4; index < 8; index++) {
      builder.modules(inverted(L_CODES[digits.charAt(index) - '0']));
    }
    return builder.modules("101").space(1).build();
  }

  /** チェックディジットを付けた値。dataLength 桁ならチェックディジットを付け、1桁多ければ確かめる。 */
  private static String withCheckDigit(String value, int dataLength, String name) {
    if (!value.matches("\\d{" + dataLength + "," + (dataLength + 1) + "}")) {
      throw new BarcodeException(
          name + " の値は、数字" + dataLength + "桁か" + (dataLength + 1) + "桁にしてください");
    }
    int check = Gs1.checkDigit(value.substring(0, dataLength));
    if (value.length() == dataLength + 1 && value.charAt(dataLength) - '0' != check) {
      throw new BarcodeException(name + " のチェックディジットが合いません（正しくは " + check + "）");
    }
    return value.substring(0, dataLength) + check;
  }

  private static Barcode encode13(String digits) {
    String parity = PARITIES[digits.charAt(0) - '0'];
    BarBuilder builder = new BarBuilder().modules("101");
    for (int index = 1; index <= 6; index++) {
      String code = L_CODES[digits.charAt(index) - '0'];
      builder.modules(parity.charAt(index - 1) == 'L' ? code : reversed(inverted(code)));
    }
    builder.modules("01010");
    for (int index = 7; index <= 12; index++) {
      builder.modules(inverted(L_CODES[digits.charAt(index) - '0']));
    }
    return builder.modules("101").space(1).build();
  }

  private static String inverted(String modules) {
    StringBuilder result = new StringBuilder();
    for (char module : modules.toCharArray()) {
      result.append(module == '1' ? '0' : '1');
    }
    return result.toString();
  }

  private static String reversed(String modules) {
    return new StringBuilder(modules).reverse().toString();
  }
}
