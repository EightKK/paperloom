package dev.paperloom.pdf.image;

import java.util.Arrays;

/**
 * WebP の可逆圧縮（VP8L）の変換と、その戻し方。Go の golang.org/x/image/vp8l（BSD ライセンス）の手順に合わせて書いた。
 * 画素は1つの int（0xAARRGGBB）で持つ。
 *
 * @param type 変換の種類（{@link #PREDICTOR} など）
 * @param oldWidth 変換する前の画像の幅
 * @param bits 升目の1辺（2 の bits 乗）。色の表では、1画素に詰めた画素の数（2 の bits 乗）
 * @param pixels 升目ごとの値、または色の表。緑を引く変換では null
 */
record Vp8lTransform(int type, int oldWidth, int bits, int[] pixels) {

  static final int PREDICTOR = 0;
  static final int CROSS_COLOR = 1;
  static final int SUBTRACT_GREEN = 2;
  static final int COLOR_INDEXING = 3;

  /** 色の表の大きさ。画像が表にない番号を使っても範囲の外を読まないよう、番号の取りうる数だけ持つ。 */
  private static final int PALETTE_SIZE = 256;
  private static final int OPAQUE_BLACK = 0xFF000000;

  static int tiles(int size, int bits) {
    return (size + (1 << bits) - 1) >> bits;
  }

  /** 色の表。書かれた値は1つ前の色との差なので、足し合わせて色に戻す。 */
  static int[] palette(int[] differences) {
    int[] palette = Arrays.copyOf(differences, PALETTE_SIZE);
    for (int index = 1; index < differences.length; index++) {
      palette[index] = add(palette[index], palette[index - 1]);
    }
    return palette;
  }

  /** 変換を戻した画素。幅の変わらない変換は、渡した配列を書き換えて返す。 */
  int[] inverse(int[] argb, int height) {
    return switch (type) {
      case PREDICTOR -> inversePredictor(argb, height);
      case CROSS_COLOR -> inverseCrossColor(argb, height);
      case SUBTRACT_GREEN -> inverseSubtractGreen(argb);
      default -> inverseColorIndexing(argb, height);
    };
  }

  private static int[] inverseSubtractGreen(int[] argb) {
    for (int p = 0; p < argb.length; p++) {
      int green = (argb[p] >>> 8) & 0xFF;
      argb[p] = add(argb[p], (green << 16) | green);
    }
    return argb;
  }

  private int[] inversePredictor(int[] argb, int height) {
    argb[0] = add(argb[0], OPAQUE_BLACK);
    for (int x = 1; x < oldWidth; x++) {
      argb[x] = add(argb[x], argb[x - 1]);
    }
    int mask = (1 << bits) - 1;
    int tilesPerRow = tiles(oldWidth, bits);
    for (int y = 1; y < height; y++) {
      int row = y * oldWidth;
      argb[row] = add(argb[row], argb[row - oldWidth]);
      int tile = (y >> bits) * tilesPerRow;
      int mode = modeOf(pixels[tile]);
      for (int x = 1; x < oldWidth; x++) {
        if ((x & mask) == 0) {
          mode = modeOf(pixels[tile + (x >> bits)]);
        }
        int p = row + x;
        argb[p] = add(argb[p], predict(mode, argb, p, p - oldWidth));
      }
    }
    return argb;
  }

  private static int modeOf(int pixel) {
    return (pixel >>> 8) & 0x0F;
  }

  /** 左・上・左上・右上の画素からの予測。右端の画素の右上は、仕様のとおり、その行の左端の画素になる。 */
  private static int predict(int mode, int[] argb, int p, int top) {
    int left = argb[p - 1];
    int up = argb[top];
    int upLeft = argb[top - 1];
    int upRight = argb[top + 1];
    return switch (mode) {
      case 0 -> OPAQUE_BLACK;
      case 1 -> left;
      case 2 -> up;
      case 3 -> upRight;
      case 4 -> upLeft;
      case 5 -> average(average(left, upRight), up);
      case 6 -> average(left, upLeft);
      case 7 -> average(left, up);
      case 8 -> average(upLeft, up);
      case 9 -> average(up, upRight);
      case 10 -> average(average(left, upLeft), average(up, upRight));
      case 11 -> select(left, up, upLeft);
      case 12 -> gradient(left, up, upLeft);
      case 13 -> halfGradient(average(left, up), upLeft);
      default -> 0;
    };
  }

  /** 成分ごとの和（256 を法とする）。隣の成分へ桁が上がらないよう、1つおきに分けて足す。 */
  private static int add(int a, int b) {
    int alphaGreen = (a & 0xFF00FF00) + (b & 0xFF00FF00);
    int redBlue = (a & 0x00FF00FF) + (b & 0x00FF00FF);
    return (alphaGreen & 0xFF00FF00) | (redBlue & 0x00FF00FF);
  }

  /** 成分ごとの平均（端数は切り捨て）。 */
  private static int average(int a, int b) {
    return (((a ^ b) & 0xFEFEFEFE) >>> 1) + (a & b);
  }

  /** Select(L, T, TL)：4つの成分すべての差で、左と上のどちらに近いかを決める。 */
  private static int select(int left, int up, int upLeft) {
    int distanceToLeft = 0;
    int distanceToTop = 0;
    for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) {
      int corner = component(upLeft, shift);
      distanceToLeft += Math.abs(corner - component(up, shift));
      distanceToTop += Math.abs(corner - component(left, shift));
    }
    return distanceToLeft < distanceToTop ? left : up;
  }

  /** 成分ごとの 左 + 上 − 左上（0〜255 に収める）。 */
  private static int gradient(int left, int up, int upLeft) {
    int result = 0;
    for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) {
      result |= clamp(component(left, shift) + component(up, shift) - component(upLeft, shift)) << shift;
    }
    return result;
  }

  /** 成分ごとの a + (a − b) / 2（0〜255 に収める）。 */
  private static int halfGradient(int a, int b) {
    int result = 0;
    for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) {
      int value = component(a, shift);
      result |= clamp(value + (value - component(b, shift)) / 2) << shift;
    }
    return result;
  }

  private static int component(int argb, int shift) {
    return (argb >>> shift) & 0xFF;
  }

  private static int clamp(int value) {
    return Math.max(0, Math.min(255, value));
  }

  private int[] inverseCrossColor(int[] argb, int height) {
    int tilesPerRow = tiles(oldWidth, bits);
    for (int y = 0; y < height; y++) {
      int tileRow = (y >> bits) * tilesPerRow;
      for (int x = 0; x < oldWidth; x++) {
        int p = y * oldWidth + x;
        argb[p] = crossColor(argb[p], pixels[tileRow + (x >> bits)]);
      }
    }
    return argb;
  }

  /** 緑から赤と青、赤から青を予測した分を足す。係数は升目の画素の青・緑・赤に、符号付きで入っている。 */
  private static int crossColor(int argb, int multipliers) {
    int greenToRed = (byte) multipliers;
    int greenToBlue = (byte) (multipliers >>> 8);
    int redToBlue = (byte) (multipliers >>> 16);
    int green = (byte) (argb >>> 8);
    int red = (component(argb, 16) + ((greenToRed * green) >> 5)) & 0xFF;
    int blue = component(argb, 0) + ((greenToBlue * green) >> 5);
    blue = (blue + ((redToBlue * (byte) red) >> 5)) & 0xFF;
    return (argb & 0xFF00FF00) | (red << 16) | blue;
  }

  private int[] inverseColorIndexing(int[] argb, int height) {
    if (bits == 0) {
      for (int p = 0; p < argb.length; p++) {
        argb[p] = pixels[component(argb[p], 8)];
      }
      return argb;
    }
    int bitsPerPixel = Byte.SIZE >> bits;
    int valueMask = (1 << bitsPerPixel) - 1;
    int packedMask = (1 << bits) - 1;
    int packedWidth = tiles(oldWidth, bits);
    int[] result = new int[oldWidth * height];
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < oldWidth; x++) {
        int packed = component(argb[y * packedWidth + (x >> bits)], 8);
        result[y * oldWidth + x] = pixels[(packed >> ((x & packedMask) * bitsPerPixel)) & valueMask];
      }
    }
    return result;
  }
}
