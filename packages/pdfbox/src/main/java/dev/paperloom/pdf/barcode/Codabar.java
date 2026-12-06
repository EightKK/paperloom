package dev.paperloom.pdf.barcode;

/**
 * NW-7（Codabar）。値の前後にスタート・ストップ文字（A〜D）を書く（例：A123456A）。
 * 太いバー・スペースは細いものの3倍で、文字の間に細いスペースを1つ入れる（最後の文字の後ろにも入れる）。
 */
final class Codabar {

  private static final String ALPHABET = "0123456789-$:/.+ABCD";
  /** 7本のバー・スペースのうち、太いものを 1 にしたビット（先頭のバーが最上位）。 */
  private static final int[] ENCODINGS = {
    0x003, 0x006, 0x009, 0x060, 0x012, 0x042, 0x021, 0x024, 0x030, 0x048,
    0x00C, 0x018, 0x045, 0x051, 0x054, 0x015, 0x01A, 0x029, 0x00B, 0x00E
  };
  private static final String START_STOP = "ABCD";
  private static final int WIDE = 3;

  private Codabar() {}

  static Barcode encode(String value) {
    if (value.length() < 2
        || START_STOP.indexOf(value.charAt(0)) < 0
        || START_STOP.indexOf(value.charAt(value.length() - 1)) < 0) {
      throw new BarcodeException("NW-7 の値は、前後にスタート・ストップ文字（A・B・C・D）を付けてください（例：A123456A）");
    }
    BarBuilder builder = new BarBuilder();
    for (int position = 0; position < value.length(); position++) {
      char character = value.charAt(position);
      int index = ALPHABET.indexOf(character);
      boolean isEdge = position == 0 || position == value.length() - 1;
      if (index < 0 || (!isEdge && START_STOP.indexOf(character) >= 0)) {
        // 𠮷 のような文字は、片割れ（char）ではなく文字の全体を知らせる。
        throw new BarcodeException(
            "NW-7 に使えない文字です（" + Character.toString(value.codePointAt(position)) + "）。数字と - $ : / . + を使えます");
      }
      StringBuilder widths = new StringBuilder();
      for (int bit = 6; bit >= 0; bit--) {
        widths.append(((ENCODINGS[index] >> bit) & 1) == 1 ? WIDE : 1);
      }
      builder.widths(widths.toString()).space(1);
    }
    return builder.build();
  }
}
