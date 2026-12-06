package dev.paperloom.pdf.barcode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * QR コード（モデル2）。値は UTF-8 のバイト列にし、数字・英数字・8ビットバイトのモードを混ぜて
 * 短くなるように分ける（分け方は BWIPP と同じ規則。漢字モードは使わない）。誤り訂正レベルで収まる
 * 最も小さい型番（1〜40）を選び、その型番に収まるなら誤り訂正レベルを指定より高くする（同じ大きさの
 * まま、汚れや欠けに強くなる）。マスクは失点が最も少ないものを選ぶ。
 */
final class QrCode {

  private static final String ALPHANUMERIC = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";
  private static final int N = 0;
  private static final int A = 1;
  private static final int B = 2;
  /** モード指示子（数字・英数字・8ビットバイト）。 */
  private static final int[] INDICATORS = {0x1, 0x2, 0x4};
  /** 文字数指示子のビット数。[モード][型番の区分（1〜9・10〜26・27〜40）]。 */
  private static final int[][] COUNT_BITS = {{10, 12, 14}, {9, 11, 13}, {8, 16, 16}};

  // モードを切り替える長さのしきい値（BWIPP の qrcode.mode... の表。型番の区分ごと）。
  private static final int[] MODE0_N_BEFORE_B = {4, 4, 5};
  private static final int[] MODE_B_A_BEFORE_B = {11, 15, 16};
  private static final int[] MODE_B_A_BEFORE_N = {12, 13, 15};
  private static final int[] MODE_B_A_BEFORE_E = {6, 7, 8};
  private static final int[] MODE_B_N_BEFORE_B = {6, 8, 9};
  private static final int[] MODE_B_N_BEFORE_A = {6, 7, 8};
  private static final int[] MODE_B_N_BEFORE_E = {3, 4, 4};
  private static final int[] MODE_A_N_BEFORE_A = {13, 15, 17};
  private static final int[] MODE_A_N_BEFORE_B = {13, 17, 18};
  private static final int[] MODE_A_N_BEFORE_E = {7, 8, 9};

  /** モードと、値のバイト列の範囲。 */
  private record Segment(int mode, int start, int length) {}

  private QrCode() {}

  /**
   * @param errorCorrection 誤り訂正レベル（L・M・Q・H）
   */
  static Barcode encode(String value, String errorCorrection) {
    int level = QrTables.levelIndex(errorCorrection);
    byte[] message = BarcodeText.utf8(value);
    List<List<Segment>> byGroup = new ArrayList<>();
    int[] lengths = new int[3];
    for (int group = 0; group < 3; group++) {
      List<Segment> segments = segments(message, group);
      byGroup.add(segments);
      lengths[group] = bitLength(segments, group);
    }
    for (int version = 1; version <= 40; version++) {
      int group = groupOf(version);
      int usedBits = lengths[group];
      if (usedBits >= 0 && usedBits <= QrTables.dataCodewords(version, level) * 8) {
        level = strongestLevel(version, level, usedBits);
        int capacityBits = QrTables.dataCodewords(version, level) * 8;
        BitBuffer bits = new BitBuffer();
        for (Segment segment : byGroup.get(group)) {
          bits.append(INDICATORS[segment.mode()], 4);
          bits.append(segment.length(), COUNT_BITS[segment.mode()][group]);
          appendData(bits, segment, message);
        }
        int[] data = finish(bits, capacityBits);
        int[] codewords = withErrorCorrection(data, version, level);
        return Barcode.matrix(QrMatrix.build(version, level, codewords));
      }
    }
    throw new BarcodeException("QR コードに入りきらない長さの値です");
  }

  private static int groupOf(int version) {
    return version <= 9 ? 0 : version <= 26 ? 1 : 2;
  }

  /** 型番を変えずに収まる、最も高い誤り訂正レベル（L・M・Q・H の順に高い）。 */
  private static int strongestLevel(int version, int level, int usedBits) {
    int strongest = level;
    for (int candidate : QrTables.levelsStrongerThan(level)) {
      if (usedBits <= QrTables.dataCodewords(version, candidate) * 8) {
        strongest = candidate;
      }
    }
    return strongest;
  }

  private static boolean isNumeric(int value) {
    return value >= '0' && value <= '9';
  }

  /** 英数字モードでだけ表せる文字（数字を除く）。 */
  private static boolean isAlphanumericOnly(int value) {
    return value < 0x80 && !isNumeric(value) && ALPHANUMERIC.indexOf(value) >= 0;
  }

  /**
   * 値をモードの並びに分ける。BWIPP の qrcode の手順（先の文字の並びを数え、しきい値の表で
   * 切り替えを決める）をそのまま写した。漢字モードと ECI は使わない（bwip-js の既定と同じ）。
   */
  private static List<Segment> segments(byte[] message, int group) {
    int length = message.length;
    int[] numN = new int[length + 1];
    int[] numA = new int[length + 1];
    int[] numAorN = new int[length + 1];
    int[] numB = new int[length + 1];
    int[] nextN = new int[length + 1];
    int[] nextA = new int[length + 1];
    int[] nextB = new int[length + 1];
    nextN[length] = 9999;
    nextA[length] = 9999;
    nextB[length] = 9999;
    for (int i = length - 1; i >= 0; i--) {
      int value = message[i] & 0xFF;
      boolean n = isNumeric(value);
      boolean a = isAlphanumericOnly(value);
      nextN[i] = n ? 0 : nextN[i + 1] + 1;
      numN[i] = n ? numN[i + 1] + 1 : 0;
      nextA[i] = a ? 0 : nextA[i + 1] + 1;
      numA[i] = a ? numA[i + 1] + 1 : 0;
      numAorN[i] = n || a ? numAorN[i + 1] + 1 : 0;
      nextB[i] = !n && !a ? 0 : nextB[i + 1] + 1;
      numB[i] = !n && !a ? numB[i + 1] + 1 : 0;
    }
    List<Segment> segments = new ArrayList<>();
    int mode = -1;
    int i = 0;
    while (i < length) {
      int next = nextMode(mode, i, group, length, numN, numA, numAorN, numB, nextN, nextA, nextB);
      if (next == mode) {
        Segment last = segments.remove(segments.size() - 1);
        segments.add(new Segment(mode, last.start(), last.length() + 1));
        i++;
      } else {
        mode = next;
        int count = mode == N ? numN[i] : mode == A ? numA[i] : numB[i];
        segments.add(new Segment(mode, i, count));
        i += count;
      }
    }
    return segments;
  }

  @SuppressWarnings("java:S107")
  private static int nextMode(
      int mode, int i, int group, int length,
      int[] numNs, int[] numAs, int[] numAorNs, int[] numBs, int[] nextNs, int[] nextAs, int[] nextBs) {
    int numN = numNs[i];
    int numA = numAs[i];
    int numAorN = numAorNs[i];
    int numB = numBs[i];
    switch (mode) {
      case -1 -> {
        if (numN >= MODE0_N_BEFORE_B[group] && nextBs[numN + i] == 0) {
          return N;
        }
        if (numN >= 1 && nextBs[numN + i] == 0) {
          return B;
        }
        if (numN >= MODE_A_N_BEFORE_E[group] && nextAs[numN + i] == 0) {
          return N;
        }
        if (numN >= 1 && numN + i == length) {
          return N;
        }
        if (numAorN >= MODE_B_A_BEFORE_E[group] && nextBs[numAorN + i] == 0) {
          return A;
        }
        if (numAorN >= 1 && numAorN + i == length) {
          return A;
        }
        return B;
      }
      case B -> {
        if (numA >= MODE_B_A_BEFORE_B[group] && nextBs[numA + i] == 0) {
          return A;
        }
        if (numA >= MODE_B_A_BEFORE_N[group] && nextNs[numA + i] == 0) {
          return A;
        }
        if (numA >= MODE_B_A_BEFORE_E[group] && numA + i == length) {
          return A;
        }
        if (numN >= MODE_B_N_BEFORE_B[group] && nextBs[numN + i] == 0) {
          return N;
        }
        if (numN >= MODE_B_N_BEFORE_A[group] && nextAs[numN + i] == 0) {
          return N;
        }
        if (numN >= MODE_B_N_BEFORE_E[group] && numN + i == length) {
          return N;
        }
        if (numAorN >= MODE_B_A_BEFORE_E[group]
            && numAorN + i == length
            && numAorN <= MODE_B_A_BEFORE_N[group]) {
          boolean shortNumbers =
              nextNs[i] >= length || numNs[nextNs[i] + i] < MODE_B_N_BEFORE_A[group];
          if (shortNumbers) {
            return A;
          }
        }
        return B;
      }
      case A -> {
        if (numB >= 1) {
          return B;
        }
        if (numN >= MODE_A_N_BEFORE_A[group] && nextAs[numN + i] == 0) {
          return N;
        }
        if (numN >= MODE_A_N_BEFORE_B[group] && nextBs[numN + i] == 0) {
          return N;
        }
        if (numN >= MODE_A_N_BEFORE_E[group] && numN + i == length) {
          return N;
        }
        return numA >= 1 || numN >= 1 ? A : B;
      }
      default -> {
        if (numB >= 1) {
          return B;
        }
        if (numA >= 1) {
          return A;
        }
        return numN >= 1 ? N : B;
      }
    }
  }

  /** モードの並びのビット数。文字数が文字数指示子に入らなければ -1。 */
  private static int bitLength(List<Segment> segments, int group) {
    int total = 0;
    for (Segment segment : segments) {
      int countBits = COUNT_BITS[segment.mode()][group];
      if (segment.length() >= 1 << countBits) {
        return -1;
      }
      int count = segment.length();
      total += 4 + countBits;
      total +=
          switch (segment.mode()) {
            case N -> count / 3 * 10 + new int[] {0, 4, 7}[count % 3];
            case A -> count / 2 * 11 + (count % 2) * 6;
            default -> count * 8;
          };
    }
    return total;
  }

  private static void appendData(BitBuffer bits, Segment segment, byte[] message) {
    int start = segment.start();
    int end = start + segment.length();
    switch (segment.mode()) {
      case N -> {
        for (int at = start; at < end; at += 3) {
          int digits = Math.min(3, end - at);
          int value = 0;
          for (int k = 0; k < digits; k++) {
            value = value * 10 + (message[at + k] - '0');
          }
          bits.append(value, digits * 3 + 1);
        }
      }
      case A -> {
        int at = start;
        for (; at + 1 < end; at += 2) {
          bits.append(ALPHANUMERIC.indexOf(message[at]) * 45 + ALPHANUMERIC.indexOf(message[at + 1]), 11);
        }
        if (at < end) {
          bits.append(ALPHANUMERIC.indexOf(message[at]), 6);
        }
      }
      default -> {
        for (int at = start; at < end; at++) {
          bits.append(message[at] & 0xFF, 8);
        }
      }
    }
  }

  /** 終端パターンと埋め草を足して、データのコード語にする。 */
  private static int[] finish(BitBuffer bits, int capacityBits) {
    bits.append(0, Math.min(4, capacityBits - bits.length()));
    bits.append(0, (8 - bits.length() % 8) % 8);
    for (int pad = 0xEC; bits.length() < capacityBits; pad ^= 0xEC ^ 0x11) {
      bits.append(pad, 8);
    }
    return bits.toBytes();
  }

  /** データをブロックに分けて誤り訂正コードを付け、ブロックを交互に並べる。 */
  private static int[] withErrorCorrection(int[] data, int version, int level) {
    int blockCount = QrTables.blockCount(version, level);
    int eccLength = QrTables.eccPerBlock(version, level);
    int totalCodewords = QrTables.rawDataModules(version) / 8;
    int shortBlocks = blockCount - totalCodewords % blockCount;
    int shortDataLength = totalCodewords / blockCount - eccLength;
    int[][] blocks = new int[blockCount][];
    int[][] eccs = new int[blockCount][];
    int offset = 0;
    for (int block = 0; block < blockCount; block++) {
      int length = shortDataLength + (block < shortBlocks ? 0 : 1);
      blocks[block] = Arrays.copyOfRange(data, offset, offset + length);
      eccs[block] = ReedSolomon.QR.errorCorrection(blocks[block], eccLength);
      offset += length;
    }
    int[] result = new int[totalCodewords];
    int position = 0;
    for (int index = 0; index <= shortDataLength; index++) {
      for (int block = 0; block < blockCount; block++) {
        if (index < blocks[block].length) {
          result[position++] = blocks[block][index];
        }
      }
    }
    for (int index = 0; index < eccLength; index++) {
      for (int block = 0; block < blockCount; block++) {
        result[position++] = eccs[block][index];
      }
    }
    return result;
  }
}
