package dev.paperloom.pdf.barcode;

/**
 * ITF-14（集合包装用商品コード）。インターリーブド 2 of 5 で、太いバーは細いバーの3倍。
 * 13桁ならチェックディジットを付け、14桁なら確かめる。空白は無視する。
 * bwip-js と同じく、バーの左右に10モジュールの余白を取り、全体を太さ4モジュールの枠（ベアラーバー）で囲む。
 */
final class Itf14 {

  /** 数字ごとの太さ（1：細い、3：太い）。5本のうち2本が太い。 */
  private static final String[] DIGITS = {
    "11331", "31113", "13113", "33111", "11313", "31311", "13311", "11133", "31131", "13131"
  };
  private static final int QUIET_ZONE = 10;

  private Itf14() {}

  static Barcode encode(String value) {
    String digits = value.replace(" ", "");
    if (!digits.matches("\\d{13,14}")) {
      throw new BarcodeException("ITF-14 の値は、数字13桁か14桁にしてください");
    }
    int check = Gs1.checkDigit(digits.substring(0, 13));
    if (digits.length() == 14 && digits.charAt(13) - '0' != check) {
      throw new BarcodeException("ITF-14 のチェックディジットが合いません（正しくは " + check + "）");
    }
    digits = digits.substring(0, 13) + check;
    BarBuilder builder = new BarBuilder();
    builder.space(Barcode.BEARER_WIDTH + QUIET_ZONE).widths("1111");
    for (int index = 0; index < 14; index += 2) {
      String bars = DIGITS[digits.charAt(index) - '0'];
      String spaces = DIGITS[digits.charAt(index + 1) - '0'];
      StringBuilder pair = new StringBuilder();
      for (int element = 0; element < 5; element++) {
        pair.append(bars.charAt(element)).append(spaces.charAt(element));
      }
      builder.widths(pair.toString());
    }
    // 終わりのパターン（太いバー・細いスペース・細いバー）と、続く細いスペース。
    builder.widths("3111").space(QUIET_ZONE + Barcode.BEARER_WIDTH);
    Barcode linear = builder.build();
    return new Barcode(Barcode.Kind.BEARER, linear.modules(), new Barcode.FourState[0]);
  }
}
