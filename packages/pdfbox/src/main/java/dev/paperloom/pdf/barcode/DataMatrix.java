package dev.paperloom.pdf.barcode;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * DataMatrix（ECC 200、正方形）。値は UTF-8 のバイト列にし、ASCII・C40・Text・X12・EDIFACT・Base256 の
 * 符号化を切り替えて短くする（{@link DataMatrixEncoder}）。収まる最も小さい大きさ（10×10〜144×144）を選ぶ。
 */
final class DataMatrix {

  /**
   * 正方形のシンボルの大きさ。
   *
   * @param size 1辺のモジュールの数
   * @param dataCodewords データのコード語の数
   * @param eccCodewords 誤り訂正のコード語の数（全ブロックの合計）
   * @param regions 1辺に並ぶデータ領域の数
   * @param blocks 誤り訂正のブロックの数
   */
  private record Size(int size, int dataCodewords, int eccCodewords, int regions, int blocks) {

    /** データ領域1つの1辺のモジュールの数（位置検出パターンを除く）。 */
    int regionSize() {
      return size / regions - 2;
    }
  }

  private static final Size[] SIZES = {
    new Size(10, 3, 5, 1, 1), new Size(12, 5, 7, 1, 1), new Size(14, 8, 10, 1, 1),
    new Size(16, 12, 12, 1, 1), new Size(18, 18, 14, 1, 1), new Size(20, 22, 18, 1, 1),
    new Size(22, 30, 20, 1, 1), new Size(24, 36, 24, 1, 1), new Size(26, 44, 28, 1, 1),
    new Size(32, 62, 36, 2, 1), new Size(36, 86, 42, 2, 1), new Size(40, 114, 48, 2, 1),
    new Size(44, 144, 56, 2, 1), new Size(48, 174, 68, 2, 1), new Size(52, 204, 84, 2, 2),
    new Size(64, 280, 112, 4, 2), new Size(72, 368, 144, 4, 4), new Size(80, 456, 192, 4, 4),
    new Size(88, 576, 224, 4, 4), new Size(96, 696, 272, 4, 4), new Size(104, 816, 336, 4, 6),
    new Size(120, 1050, 408, 6, 6), new Size(132, 1304, 496, 6, 8), new Size(144, 1558, 620, 6, 10)
  };
  private static final int PAD = 129;

  private DataMatrix() {}

  static Barcode encode(String value) {
    byte[] bytes = BarcodeText.utf8(value);
    int[] message = new int[bytes.length];
    for (int index = 0; index < bytes.length; index++) {
      message[index] = bytes[index] & 0xFF;
    }
    return symbolOf(DataMatrixEncoder.encode(message));
  }

  /**
   * GS1 DataMatrix。値は (01)04912345678904(10)ABC のように AI を括弧で囲んで書く。
   * 先頭に FNC1 を置き、長さの決まっていない AI の後（最後の AI を除く）にも FNC1 を置く。
   * BWIPP の gs1datamatrix と同じく、必要な AI がそろっているかも確かめる。
   */
  static Barcode encodeGs1(String value) {
    List<Gs1.Element> elements = Gs1.parseCheckingRequisites(value);
    List<Integer> message = new ArrayList<>();
    message.add(DataMatrixEncoder.FNC1);
    for (int index = 0; index < elements.size(); index++) {
      Gs1.Element element = elements.get(index);
      for (byte item : (element.ai() + element.data()).getBytes(StandardCharsets.US_ASCII)) {
        message.add(item & 0xFF);
      }
      if (!element.fixedLength() && index < elements.size() - 1) {
        message.add(DataMatrixEncoder.FNC1);
      }
    }
    return symbolOf(DataMatrixEncoder.encode(message.stream().mapToInt(Integer::intValue).toArray()));
  }

  private static Barcode symbolOf(List<Integer> data) {
    Size size = null;
    for (Size candidate : SIZES) {
      if (candidate.dataCodewords() >= data.size()) {
        size = candidate;
        break;
      }
    }
    if (size == null) {
      throw new BarcodeException("DataMatrix に入りきらない長さの値です");
    }
    int[] codewords = withErrorCorrection(padded(data, size.dataCodewords()), size);
    return Barcode.matrix(symbol(size, DataMatrixPlacement.place(codewords, size.regions() * size.regionSize())));
  }

  /** 余ったコード語を埋め草で埋める。2つ目からは位置で決まる値にする（253 の擬似乱数化）。 */
  private static int[] padded(List<Integer> data, int capacity) {
    int[] result = new int[capacity];
    for (int index = 0; index < capacity; index++) {
      if (index < data.size()) {
        result[index] = data.get(index);
      } else if (index == data.size()) {
        result[index] = PAD;
      } else {
        int pseudo = (149 * (index + 1)) % 253 + 1;
        int pad = PAD + pseudo;
        result[index] = pad <= 254 ? pad : pad - 254;
      }
    }
    return result;
  }

  /** ブロックごとに誤り訂正コードを付ける。コード語は順にブロックへ振り分ける。 */
  private static int[] withErrorCorrection(int[] data, Size size) {
    int blocks = size.blocks();
    int eccPerBlock = size.eccCodewords() / blocks;
    int[] result = new int[data.length + size.eccCodewords()];
    System.arraycopy(data, 0, result, 0, data.length);
    for (int block = 0; block < blocks; block++) {
      List<Integer> blockData = new ArrayList<>();
      for (int index = block; index < data.length; index += blocks) {
        blockData.add(data[index]);
      }
      int[] ecc = ReedSolomon.DATA_MATRIX.errorCorrection(blockData.stream().mapToInt(Integer::intValue).toArray(), eccPerBlock);
      // 144×144 だけは、誤り訂正のブロックを並べる位置が2つずれる（規格の図のとおり。BWIPP も同じ）。
      int slot = size.size() == 144 ? (block + 2) % blocks : block;
      for (int index = 0; index < eccPerBlock; index++) {
        result[data.length + slot + index * blocks] = ecc[index];
      }
    }
    return result;
  }

  /** データ領域の並びに、位置検出パターン（左と下の実線、上と右の点線）を足す。 */
  private static boolean[][] symbol(Size size, boolean[][] mapping) {
    int regionSize = size.regionSize();
    int outer = regionSize + 2;
    boolean[][] modules = new boolean[size.size()][size.size()];
    for (int regionRow = 0; regionRow < size.regions(); regionRow++) {
      for (int regionColumn = 0; regionColumn < size.regions(); regionColumn++) {
        int top = regionRow * outer;
        int left = regionColumn * outer;
        for (int index = 0; index < outer; index++) {
          modules[top + outer - 1][left + index] = true;
          modules[top][left + index] = index % 2 == 0;
          modules[top + index][left] = true;
          modules[top + index][left + outer - 1] = (outer - 1 - index) % 2 == 0;
        }
        for (int row = 0; row < regionSize; row++) {
          for (int column = 0; column < regionSize; column++) {
            modules[top + 1 + row][left + 1 + column] =
                mapping[regionRow * regionSize + row][regionColumn * regionSize + column];
          }
        }
      }
    }
    return modules;
  }

  private static boolean isDigit(int value) {
    return value >= '0' && value <= '9';
  }
}
