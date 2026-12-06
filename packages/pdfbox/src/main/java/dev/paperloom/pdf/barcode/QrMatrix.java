package dev.paperloom.pdf.barcode;

import java.util.Arrays;

/**
 * QR コードのモジュールの配置。機能パターン（位置検出・タイミング・位置合わせ）を描き、
 * コード語をジグザグに置き、8種類のマスクのうち失点が最も少ないものを選ぶ。
 * 座標は [行][列]（y・x）で持つ。
 */
final class QrMatrix {

  private static final int PENALTY_RUN = 3;
  private static final int PENALTY_BLOCK = 3;
  private static final int PENALTY_FINDER = 40;
  private static final int PENALTY_BALANCE = 10;

  private final int size;
  private final boolean[][] modules;
  private final boolean[][] isFunction;

  private QrMatrix(int version) {
    size = QrTables.size(version);
    modules = new boolean[size][size];
    isFunction = new boolean[size][size];
  }

  static boolean[][] build(int version, int level, int[] codewords) {
    QrMatrix matrix = new QrMatrix(version);
    matrix.drawFunctionPatterns(version);
    matrix.placeCodewords(codewords);
    int bestMask = 0;
    int bestPenalty = Integer.MAX_VALUE;
    matrix.reserveForEvaluation(version);
    for (int mask = 0; mask < 8; mask++) {
      matrix.applyMask(mask);
      int penalty = matrix.penalty();
      if (penalty < bestPenalty) {
        bestMask = mask;
        bestPenalty = penalty;
      }
      matrix.applyMask(mask);
    }
    matrix.applyMask(bestMask);
    matrix.drawFormatBits(level, bestMask);
    matrix.drawVersion(version);
    return matrix.modules;
  }

  private void drawFunctionPatterns(int version) {
    for (int index = 0; index < size; index++) {
      setFunction(6, index, index % 2 == 0);
      setFunction(index, 6, index % 2 == 0);
    }
    drawFinder(3, 3);
    drawFinder(size - 4, 3);
    drawFinder(3, size - 4);
    int[] positions = QrTables.alignmentPositions(version);
    int last = positions.length - 1;
    for (int row = 0; row < positions.length; row++) {
      for (int column = 0; column < positions.length; column++) {
        boolean overlapsFinder =
            (row == 0 && column == 0) || (row == 0 && column == last) || (row == last && column == 0);
        if (!overlapsFinder) {
          drawAlignment(positions[column], positions[row]);
        }
      }
    }
    drawFormatBits(0, 0);
    drawVersion(version);
  }

  private void drawFinder(int centerX, int centerY) {
    for (int dy = -4; dy <= 4; dy++) {
      for (int dx = -4; dx <= 4; dx++) {
        int distance = Math.max(Math.abs(dx), Math.abs(dy));
        int x = centerX + dx;
        int y = centerY + dy;
        if (x >= 0 && x < size && y >= 0 && y < size) {
          setFunction(x, y, distance != 2 && distance != 4);
        }
      }
    }
  }

  private void drawAlignment(int centerX, int centerY) {
    for (int dy = -2; dy <= 2; dy++) {
      for (int dx = -2; dx <= 2; dx++) {
        setFunction(centerX + dx, centerY + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
      }
    }
  }

  /**
   * マスクを選ぶ間の、形式情報・型番情報の場所の色。形式情報は暗、型番情報と暗モジュールは明として
   * 失点を数える（どのマスクでも同じ条件で比べるため。選んだ後に本来の値を書く）。
   */
  private void reserveForEvaluation(int version) {
    drawFormatBits(0, 0);
    for (int y = 0; y < size; y++) {
      for (int x = 0; x < size; x++) {
        if (isFormatModule(x, y)) {
          modules[y][x] = true;
        }
      }
    }
    modules[size - 8][8] = false;
    if (version >= 7) {
      for (int index = 0; index < 18; index++) {
        modules[index / 3][size - 11 + index % 3] = false;
        modules[size - 11 + index % 3][index / 3] = false;
      }
    }
  }

  /** 形式情報の場所か（暗モジュールを除く）。 */
  private boolean isFormatModule(int x, int y) {
    boolean nearTopLeft = (x == 8 && y <= 8 && y != 6) || (y == 8 && x <= 8 && x != 6);
    boolean nearTopRight = y == 8 && x >= size - 8;
    boolean nearBottomLeft = x == 8 && y >= size - 7;
    return nearTopLeft || nearTopRight || nearBottomLeft;
  }

  /** 形式情報（誤り訂正レベルとマスク）を BCH 符号にして、2か所に書く。 */
  private void drawFormatBits(int level, int mask) {
    int data = QrTables.formatBits(level) << 3 | mask;
    int remainder = data;
    for (int step = 0; step < 10; step++) {
      remainder = (remainder << 1) ^ ((remainder >>> 9) * 0x537);
    }
    int bits = (data << 10 | remainder) ^ 0x5412;
    for (int index = 0; index <= 5; index++) {
      setFunction(8, index, bit(bits, index));
    }
    setFunction(8, 7, bit(bits, 6));
    setFunction(8, 8, bit(bits, 7));
    setFunction(7, 8, bit(bits, 8));
    for (int index = 9; index < 15; index++) {
      setFunction(14 - index, 8, bit(bits, index));
    }
    for (int index = 0; index < 8; index++) {
      setFunction(size - 1 - index, 8, bit(bits, index));
    }
    for (int index = 8; index < 15; index++) {
      setFunction(8, size - 15 + index, bit(bits, index));
    }
    setFunction(8, size - 8, true);
  }

  /** 型番情報（型番7以上）を BCH 符号にして、2か所に書く。 */
  private void drawVersion(int version) {
    if (version < 7) {
      return;
    }
    int remainder = version;
    for (int step = 0; step < 12; step++) {
      remainder = (remainder << 1) ^ ((remainder >>> 11) * 0x1F25);
    }
    int bits = version << 12 | remainder;
    for (int index = 0; index < 18; index++) {
      boolean dark = bit(bits, index);
      int a = size - 11 + index % 3;
      int b = index / 3;
      setFunction(a, b, dark);
      setFunction(b, a, dark);
    }
  }

  /** コード語を、右下から2列ずつ上下にジグザグに置く。 */
  private void placeCodewords(int[] codewords) {
    int bitIndex = 0;
    for (int right = size - 1; right >= 1; right -= 2) {
      if (right == 6) {
        right = 5;
      }
      for (int vertical = 0; vertical < size; vertical++) {
        for (int offset = 0; offset < 2; offset++) {
          int x = right - offset;
          boolean upward = ((right + 1) & 2) == 0;
          int y = upward ? size - 1 - vertical : vertical;
          if (!isFunction[y][x] && bitIndex < codewords.length * 8) {
            modules[y][x] = ((codewords[bitIndex >>> 3] >>> (7 - (bitIndex & 7))) & 1) == 1;
            bitIndex++;
          }
        }
      }
    }
  }

  /** マスクをかける（同じマスクをもう一度かけると元に戻る）。 */
  private void applyMask(int mask) {
    for (int y = 0; y < size; y++) {
      for (int x = 0; x < size; x++) {
        if (!isFunction[y][x] && masked(mask, x, y)) {
          modules[y][x] = !modules[y][x];
        }
      }
    }
  }

  private static boolean masked(int mask, int x, int y) {
    return switch (mask) {
      case 0 -> (x + y) % 2 == 0;
      case 1 -> y % 2 == 0;
      case 2 -> x % 3 == 0;
      case 3 -> (x + y) % 3 == 0;
      case 4 -> (x / 3 + y / 2) % 2 == 0;
      case 5 -> x * y % 2 + x * y % 3 == 0;
      case 6 -> (x * y % 2 + x * y % 3) % 2 == 0;
      default -> ((x + y) % 2 + x * y % 3) % 2 == 0;
    };
  }

  /**
   * マスクの失点。同じ色の5つ以上の連続、2×2 の塊、位置検出パターンに似た並び（暗1・明1・暗3・明1・暗1）、
   * 明暗の偏りを数える。似た並びは、シンボルの端に接するか、片側に明4以上があるときに数える。
   */
  private int penalty() {
    int result = 0;
    for (int line = 0; line < size; line++) {
      result += linePenalty(runLengths(line, false)) + linePenalty(runLengths(line, true));
    }
    int dark = 0;
    for (int y = 0; y < size; y++) {
      for (int x = 0; x < size; x++) {
        dark += modules[y][x] ? 1 : 0;
        if (x < size - 1
            && y < size - 1
            && modules[y][x] == modules[y][x + 1]
            && modules[y][x] == modules[y + 1][x]
            && modules[y][x] == modules[y + 1][x + 1]) {
          result += PENALTY_BLOCK;
        }
      }
    }
    double darkPercent = dark * 100.0 / (size * size);
    return result + (int) (Math.abs(darkPercent - 50) / 5) * PENALTY_BALANCE;
  }

  /** 1行（または1列）の、色の連続の長さ。明から数える（先頭が暗なら最初は 0）。 */
  private int[] runLengths(int line, boolean horizontal) {
    int[] runs = new int[size + 1];
    int count = 0;
    boolean color = false;
    int length = 0;
    for (int position = 0; position < size; position++) {
      boolean module = horizontal ? modules[line][position] : modules[position][line];
      if (module == color) {
        length++;
      } else {
        runs[count++] = length;
        color = module;
        length = 1;
      }
    }
    runs[count++] = length;
    return Arrays.copyOf(runs, count);
  }

  private static int linePenalty(int[] runs) {
    int result = 0;
    for (int run : runs) {
      if (run >= 5) {
        result += PENALTY_RUN + run - 5;
      }
    }
    for (int index = 3; index <= runs.length - 3; index += 2) {
      int unit = runs[index] / 3;
      boolean finderLike =
          runs[index] % 3 == 0
              && runs[index - 2] == unit
              && runs[index - 1] == unit
              && runs[index + 1] == unit
              && runs[index + 2] == unit;
      if (!finderLike) {
        continue;
      }
      boolean atEdge = index == 3 || index + 4 >= runs.length;
      if (atEdge || runs[index - 3] >= 4 || runs[index + 3] >= 4) {
        result += PENALTY_FINDER;
      }
    }
    return result;
  }

  private void setFunction(int x, int y, boolean dark) {
    modules[y][x] = dark;
    isFunction[y][x] = true;
  }

  private static boolean bit(int value, int index) {
    return ((value >>> index) & 1) == 1;
  }
}
