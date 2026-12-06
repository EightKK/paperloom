package dev.paperloom.pdf.barcode;

import java.util.BitSet;

/**
 * ビットを先頭から順に足していく入れ物。
 */
final class BitBuffer {

  private final BitSet bits = new BitSet();
  private int length;

  /** value の下位 count ビットを、上位から順に足す。 */
  void append(int value, int count) {
    for (int bit = count - 1; bit >= 0; bit--) {
      bits.set(length++, ((value >>> bit) & 1) == 1);
    }
  }

  int length() {
    return length;
  }

  /** 8ビットずつのコード語にする（長さは8の倍数にしてから呼ぶ）。 */
  int[] toBytes() {
    int[] result = new int[length / 8];
    for (int index = 0; index < length; index++) {
      if (bits.get(index)) {
        result[index / 8] |= 0x80 >>> (index % 8);
      }
    }
    return result;
  }
}
