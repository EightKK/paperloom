package dev.paperloom.pdf.barcode;

import dev.paperloom.pdf.definition.Defaults;

/**
 * QR コードの型番（1〜40）と誤り訂正レベルごとの値（JIS X 0510 の表）。
 */
final class QrTables {

  /** 誤り訂正レベルの並び（表の行の順）。 */
  private static final String LEVELS = "LMQH";
  /** 形式情報に書く、誤り訂正レベルの値（L=01、M=00、Q=11、H=10）。 */
  private static final int[] FORMAT_BITS = {1, 0, 3, 2};

  /** 1ブロックあたりの誤り訂正コード語の数。[レベル][型番]。 */
  private static final int[][] ECC_PER_BLOCK = {
    {-1, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28, 28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30},
    {-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28},
    {-1, 13, 22, 18, 26, 18, 24, 18, 22, 20, 24, 28, 26, 24, 20, 30, 24, 28, 28, 26, 30, 28, 30, 30, 30, 30, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30},
    {-1, 17, 28, 22, 16, 22, 28, 26, 26, 24, 28, 24, 28, 22, 24, 24, 30, 28, 28, 26, 28, 30, 24, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30}
  };

  /** 誤り訂正のブロックの数。[レベル][型番]。 */
  private static final int[][] BLOCK_COUNT = {
    {-1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8, 8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25},
    {-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49},
    {-1, 1, 1, 2, 2, 4, 4, 6, 6, 8, 8, 8, 10, 12, 16, 12, 17, 16, 18, 21, 20, 23, 23, 25, 27, 29, 34, 34, 35, 38, 40, 43, 45, 48, 51, 53, 56, 59, 62, 65, 68},
    {-1, 1, 1, 2, 4, 4, 4, 5, 6, 8, 8, 11, 11, 16, 16, 18, 16, 19, 21, 25, 25, 25, 34, 30, 32, 35, 37, 40, 42, 45, 48, 51, 54, 57, 60, 63, 66, 70, 74, 77, 81}
  };

  private QrTables() {}

  static int levelIndex(String level) {
    int index = LEVELS.indexOf(level == null || level.isEmpty() ? Defaults.QR_ERROR_CORRECTION : level);
    if (index < 0 || level.length() > 1) {
      throw new BarcodeException("QR コードの誤り訂正レベルは L・M・Q・H のいずれかです");
    }
    return index;
  }

  /** level より高い誤り訂正レベル（弱い順）。表の並び L・M・Q・H がそのまま強さの順。 */
  static int[] levelsStrongerThan(int level) {
    int[] result = new int[LEVELS.length() - 1 - level];
    for (int index = 0; index < result.length; index++) {
      result[index] = level + 1 + index;
    }
    return result;
  }

  static int formatBits(int level) {
    return FORMAT_BITS[level];
  }

  static int eccPerBlock(int version, int level) {
    return ECC_PER_BLOCK[level][version];
  }

  static int blockCount(int version, int level) {
    return BLOCK_COUNT[level][version];
  }

  /** 1辺のモジュールの数。 */
  static int size(int version) {
    return version * 4 + 17;
  }

  /** データと誤り訂正コードに使えるモジュールの数（機能パターンと形式・型番情報を除く）。 */
  static int rawDataModules(int version) {
    int result = (16 * version + 128) * version + 64;
    if (version >= 2) {
      int alignments = version / 7 + 2;
      result -= (25 * alignments - 10) * alignments - 55;
      if (version >= 7) {
        result -= 36;
      }
    }
    return result;
  }

  /** データのコード語の数。 */
  static int dataCodewords(int version, int level) {
    return rawDataModules(version) / 8 - eccPerBlock(version, level) * blockCount(version, level);
  }

  /** 位置合わせパターンの中心の座標（行・列で共通）。 */
  static int[] alignmentPositions(int version) {
    if (version == 1) {
      return new int[0];
    }
    int count = version / 7 + 2;
    int step = (version * 8 + count * 3 + 5) / (count * 4 - 4) * 2;
    int[] positions = new int[count];
    positions[0] = 6;
    for (int index = count - 1, position = size(version) - 7; index >= 1; index--, position -= step) {
      positions[index] = position;
    }
    return positions;
  }
}
