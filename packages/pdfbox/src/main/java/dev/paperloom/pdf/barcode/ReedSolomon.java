package dev.paperloom.pdf.barcode;

/**
 * ガロア体 GF(256) のリード・ソロモン符号。QR コードと DataMatrix の誤り訂正コードを作る。
 */
final class ReedSolomon {

  /** QR コード：既約多項式 x^8+x^4+x^3+x^2+1、生成多項式の根は α^0 から。 */
  static final ReedSolomon QR = new ReedSolomon(0x11D, 0);
  /** DataMatrix：既約多項式 x^8+x^5+x^3+x^2+1、生成多項式の根は α^1 から。 */
  static final ReedSolomon DATA_MATRIX = new ReedSolomon(0x12D, 1);

  private final int[] exp = new int[512];
  private final int[] log = new int[256];
  private final int firstRoot;

  private ReedSolomon(int primitive, int firstRoot) {
    this.firstRoot = firstRoot;
    int value = 1;
    for (int power = 0; power < 255; power++) {
      exp[power] = value;
      log[value] = power;
      value <<= 1;
      if (value >= 256) {
        value ^= primitive;
      }
    }
    for (int power = 255; power < 512; power++) {
      exp[power] = exp[power - 255];
    }
  }

  /** data に続ける、degree 個の誤り訂正コード。 */
  int[] errorCorrection(int[] data, int degree) {
    int[] generator = generator(degree);
    int[] remainder = new int[degree];
    for (int value : data) {
      int factor = value ^ remainder[0];
      System.arraycopy(remainder, 1, remainder, 0, degree - 1);
      remainder[degree - 1] = 0;
      for (int index = 0; index < degree; index++) {
        remainder[index] ^= multiply(generator[index + 1], factor);
      }
    }
    return remainder;
  }

  /** 生成多項式の係数（最高次の 1 から並べる。長さ degree + 1）。 */
  private int[] generator(int degree) {
    int[] coefficients = {1};
    for (int root = 0; root < degree; root++) {
      int[] next = new int[coefficients.length + 1];
      int alpha = exp[root + firstRoot];
      for (int index = 0; index < coefficients.length; index++) {
        next[index] ^= coefficients[index];
        next[index + 1] ^= multiply(coefficients[index], alpha);
      }
      coefficients = next;
    }
    return coefficients;
  }

  private int multiply(int left, int right) {
    if (left == 0 || right == 0) {
      return 0;
    }
    return exp[log[left] + log[right]];
  }
}
