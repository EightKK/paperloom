package dev.paperloom.pdf.image;

/**
 * VP8 の輝度・色差を色（0xAARRGGBB）にする。libwebp の既定と同じく、色差は「なめらかな拡大」（縦横の近い2点を
 * 9:3:3:1 で混ぜる）で画素ごとに求め、14 ビットの固定小数点の式で色にする。
 */
final class YuvConverter {

  private YuvConverter() {}

  /** 結果は1画素を1つの 0xAARRGGBB にした配列。alpha が null なら不透明。 */
  static int[] toArgb(Vp8Decoder.Frame frame, byte[] alpha) {
    int width = frame.width();
    int height = frame.height();
    // 大きさは Vp8Decoder が上限（ImageLimits）の中にあると確かめている。上限を変えても桁あふれで小さな配列を
    // 作らないよう、掛け算は桁あふれを例外にする。
    int[] argb = new int[Math.multiplyExact(width, height)];
    int chromaHeight = (height + 1) / 2;
    for (int y = 0; y < height; y++) {
      int near = y >> 1;
      int far = (y & 1) == 1 ? near + 1 : near - 1;
      far = Math.max(0, Math.min(chromaHeight - 1, far));
      if (y == height - 1 && (y & 1) == 1) {
        far = near;
      }
      row(frame, y, near, far, argb);
    }
    if (alpha != null) {
      for (int i = 0; i < argb.length; i++) {
        argb[i] = (argb[i] & 0xFFFFFF) | (alpha[i] << 24);
      }
    }
    return argb;
  }

  /**
   * libwebp の UpsampleRgbaLinePair の片側。nearRow が近い色差の行、farRow が遠い行で、横も同じ考え方で
   * 2点を選ぶ。両端の画素は横に1点しかないので縦だけを 3:1 で混ぜる。
   */
  private static void row(Vp8Decoder.Frame frame, int y, int nearRow, int farRow, int[] argb) {
    int width = frame.width();
    byte[] cb = frame.cb();
    byte[] cr = frame.cr();
    int stride = frame.cStride();
    int near = nearRow * stride;
    int far = farRow * stride;
    int luma = y * frame.yStride();
    int out = y * width;
    {
      int u = (3 * (cb[near] & 0xFF) + (cb[far] & 0xFF) + 2) >> 2;
      int v = (3 * (cr[near] & 0xFF) + (cr[far] & 0xFF) + 2) >> 2;
      put(argb, out, frame.y()[luma] & 0xFF, u, v);
    }
    int lastPair = (width - 1) >> 1;
    for (int x = 1; x <= lastPair; x++) {
      int u0 = pair(cb, near + x - 1, near + x, far + x - 1, far + x, false);
      int v0 = pair(cr, near + x - 1, near + x, far + x - 1, far + x, false);
      put(argb, out + 2 * x - 1, frame.y()[luma + 2 * x - 1] & 0xFF, u0, v0);
      int u1 = pair(cb, near + x - 1, near + x, far + x - 1, far + x, true);
      int v1 = pair(cr, near + x - 1, near + x, far + x - 1, far + x, true);
      put(argb, out + 2 * x, frame.y()[luma + 2 * x] & 0xFF, u1, v1);
    }
    if ((width & 1) == 0) {
      int c = width / 2 - 1;
      int u = (3 * (cb[near + c] & 0xFF) + (cb[far + c] & 0xFF) + 2) >> 2;
      int v = (3 * (cr[near + c] & 0xFF) + (cr[far + c] & 0xFF) + 2) >> 2;
      put(argb, out + width - 1, frame.y()[luma + width - 1] & 0xFF, u, v);
    }
  }

  /**
   * 色差の4点（nl = 近い行の左、nr = 近い行の右、fl・fr は遠い行）から1画素分を求める。right が偽なら左の
   * 画素（左の列に近い）、真なら右の画素。libwebp の diag_12 と diag_03 の式そのもの。
   */
  private static int pair(byte[] plane, int nl, int nr, int fl, int fr, boolean right) {
    int a = plane[nl] & 0xFF;
    int b = plane[nr] & 0xFF;
    int c = plane[fl] & 0xFF;
    int d = plane[fr] & 0xFF;
    int avg = a + b + c + d + 8;
    if (!right) {
      int diag = (avg + 2 * (b + c)) >> 3;
      return (diag + a) >> 1;
    }
    int diag = (avg + 2 * (a + d)) >> 3;
    return (diag + b) >> 1;
  }

  private static int multHi(int v, int coeff) {
    return (v * coeff) >> 8;
  }

  private static int clip8(int v) {
    return (v & ~((256 << 6) - 1)) == 0 ? v >> 6 : v < 0 ? 0 : 255;
  }

  private static void put(int[] argb, int at, int y, int u, int v) {
    int red = clip8(multHi(y, 19077) + multHi(v, 26149) - 14234);
    int green = clip8(multHi(y, 19077) - multHi(u, 6419) - multHi(v, 13320) + 8708);
    int blue = clip8(multHi(y, 19077) + multHi(u, 33050) - 17685);
    argb[at] = 0xFF000000 | (red << 16) | (green << 8) | blue;
  }
}
