package dev.paperloom.pdf.barcode;

import dev.paperloom.pdf.barcode.Barcode.FourState;

/**
 * 郵便のカスタマバーコード（4状態）。値は郵便番号7桁と住所表示番号（数字・英大文字・ハイフン）。
 * スタート・20文字分のデータ（足りない分は CC4 で埋める）・チェックディジット・ストップの67本のバーにする。
 * 英字は制御コード（CC1〜CC3）と数字の2文字で表す。
 */
final class JapanPost {

  /** 文字ごとの3本のバー（0：タイミング、1：下、2：上、3：上下）。0〜9・ハイフン・CC1〜CC8。 */
  private static final String[] CODES = {
    "300", "330", "312", "132", "321", "303", "123", "231", "213", "033", "030",
    "120", "102", "210", "012", "201", "021", "003", "333"
  };
  private static final String START = "31";
  private static final String STOP = "13";
  private static final String CHARACTERS = "0123456789-ABCDEFGHIJKLMNOPQRSTUVWXYZ";
  private static final int DATA_LENGTH = 20;
  /** 余った桁を埋める CC4 の番号。 */
  private static final int FILLER = 14;

  private JapanPost() {}

  static Barcode encode(String value) {
    if (!value.matches("[0-9A-Z\\-]+")) {
      throw new BarcodeException("カスタマバーコードの値は、数字・英大文字・ハイフンで書いてください");
    }
    int[] digits = new int[DATA_LENGTH];
    int length = 0;
    for (char character : value.toCharArray()) {
      int index = CHARACTERS.indexOf(character);
      if (index >= 11) {
        // 英字：A〜J は CC1、K〜T は CC2、U〜Z は CC3 の後に数字を続ける。
        length = put(digits, length, (index - 1) / 10 + 10);
        length = put(digits, length, (index - 1) % 10);
      } else {
        length = put(digits, length, index);
      }
    }
    int sum = 0;
    StringBuilder bars = new StringBuilder(START);
    for (int position = 0; position < DATA_LENGTH; position++) {
      int digit = position < length ? digits[position] : FILLER;
      sum += digit;
      bars.append(CODES[digit]);
    }
    bars.append(CODES[(19 - sum % 19) % 19]).append(STOP);
    FourState[] states = new FourState[bars.length()];
    for (int index = 0; index < states.length; index++) {
      states[index] =
          switch (bars.charAt(index)) {
            case '0' -> FourState.TRACKER;
            case '1' -> FourState.DESCENDER;
            case '2' -> FourState.ASCENDER;
            default -> FourState.FULL;
          };
    }
    return new Barcode(Barcode.Kind.FOUR_STATE, new boolean[0][], states);
  }

  private static int put(int[] digits, int length, int digit) {
    if (length >= DATA_LENGTH) {
      throw new BarcodeException("カスタマバーコードに入りきらない長さの値です（英字を含めて20文字まで）");
    }
    digits[length] = digit;
    return length + 1;
  }
}
