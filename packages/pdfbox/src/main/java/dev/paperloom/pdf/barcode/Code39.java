package dev.paperloom.pdf.barcode;

/**
 * Code 39。前後にスタート・ストップ文字（*）を付ける。チェックディジットは付けない。
 * 太いバー・スペースは細いものの3倍で、文字の間に細いスペースを1つ入れる（最後の文字の後ろにも入れる）。
 */
final class Code39 {

  private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-. $/+%*";
  /** 9本のバー・スペースのうち、太いものを 1 にしたビット（先頭のバーが最上位）。 */
  private static final int[] ENCODINGS = {
    0x034, 0x121, 0x061, 0x160, 0x031, 0x130, 0x070, 0x025, 0x124, 0x064,
    0x109, 0x049, 0x148, 0x019, 0x118, 0x058, 0x00D, 0x10C, 0x04C, 0x01C,
    0x103, 0x043, 0x142, 0x013, 0x112, 0x052, 0x007, 0x106, 0x046, 0x016,
    0x181, 0x0C1, 0x1C0, 0x091, 0x190, 0x0D0, 0x085, 0x184, 0x0C4, 0x0A8,
    0x0A2, 0x08A, 0x02A, 0x094
  };
  private static final int WIDE = 3;

  private Code39() {}

  static Barcode encode(String value) {
    BarBuilder builder = new BarBuilder();
    append(builder, '*');
    // 1文字ずつ（コードポイントで）読む。char で読むと、𠮷 のような文字の片割れだけを知らせてしまう。
    for (int character : value.codePoints().toArray()) {
      int index = ALPHABET.indexOf(character);
      if (index < 0 || character == '*') {
        throw new BarcodeException(
            "Code 39 に使えない文字です（" + Character.toString(character) + "）。数字・英大文字・- . 空白 $ / + % を使えます");
      }
      append(builder, (char) character);
    }
    append(builder, '*');
    return builder.build();
  }

  private static void append(BarBuilder builder, char character) {
    int encoding = ENCODINGS[ALPHABET.indexOf(character)];
    StringBuilder widths = new StringBuilder();
    for (int bit = 8; bit >= 0; bit--) {
      widths.append(((encoding >> bit) & 1) == 1 ? WIDE : 1);
    }
    builder.widths(widths.toString()).space(1);
  }
}
