package dev.paperloom.pdf.image;

import java.io.IOException;

/**
 * WebP の可逆圧縮（VP8L）を読む。Go の golang.org/x/image/vp8l（BSD ライセンス）の手順に合わせて書いた。
 * 画素は、1画素を1つの int（0xAARRGGBB）にした配列で返す。成分ごとに int を使うと、上限の大きさの画像で 640MB になり、
 * 帳票を作るプロセスのメモリを使い果たす。
 */
final class Vp8lDecoder {

  private static final int COLOR_CACHE_MULTIPLIER = 0x1e35a7bd;
  private static final int[] DISTANCE_MAP = {
    0x18, 0x07, 0x17, 0x19, 0x28, 0x06, 0x27, 0x29, 0x16, 0x1a, 0x26, 0x2a, 0x38, 0x05, 0x37, 0x39, 0x15, 0x1b, 0x36, 0x3a,
    0x25, 0x2b, 0x48, 0x04, 0x47, 0x49, 0x14, 0x1c, 0x35, 0x3b, 0x46, 0x4a, 0x24, 0x2c, 0x58, 0x45, 0x4b, 0x34, 0x3c, 0x03,
    0x57, 0x59, 0x13, 0x1d, 0x56, 0x5a, 0x23, 0x2d, 0x44, 0x4c, 0x55, 0x5b, 0x33, 0x3d, 0x68, 0x02, 0x67, 0x69, 0x12, 0x1e,
    0x66, 0x6a, 0x22, 0x2e, 0x54, 0x5c, 0x43, 0x4d, 0x65, 0x6b, 0x32, 0x3e, 0x78, 0x01, 0x77, 0x79, 0x53, 0x5d, 0x11, 0x1f,
    0x64, 0x6c, 0x42, 0x4e, 0x76, 0x7a, 0x21, 0x2f, 0x75, 0x7b, 0x31, 0x3f, 0x63, 0x6d, 0x52, 0x5e, 0x00, 0x74, 0x7c, 0x41,
    0x4f, 0x10, 0x20, 0x62, 0x6e, 0x30, 0x73, 0x7d, 0x51, 0x5f, 0x40, 0x72, 0x7e, 0x61, 0x6f, 0x50, 0x71, 0x7f, 0x60, 0x70,
  };
  private static final int[] CODE_LENGTH_ORDER = {17, 18, 0, 1, 2, 3, 4, 5, 16, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15};
  private static final int[] REPEAT_BITS = {2, 3, 7};
  private static final int[] REPEAT_OFFSETS = {3, 3, 11};
  private static final int[] ALPHABET_SIZES = {256 + 24, 256, 256, 256, 40};

  /** 読んだ画像。pixels は1画素が1つの 0xAARRGGBB。 */
  record Image(int width, int height, int[] pixels) {}

  private final byte[] data;
  private int position;
  private long bits;
  private int bitCount;

  private Vp8lDecoder(byte[] data, int offset) {
    this.data = data;
    this.position = offset;
  }

  /** VP8L のデータ（チャンクの中身。先頭は 0x2f）を読む。 */
  static Image decode(byte[] data, int offset) throws IOException {
    Vp8lDecoder decoder = new Vp8lDecoder(data, offset);
    if (decoder.read(8) != 0x2f) {
      throw new IOException("VP8L の見出しが正しくありません");
    }
    int width = decoder.read(14) + 1;
    int height = decoder.read(14) + 1;
    decoder.read(1);
    if (decoder.read(3) != 0) {
      throw new IOException("VP8L の版が正しくありません");
    }
    return decoder.image(width, height);
  }

  /** 可逆圧縮の画素だけ（WebP の透明度のチャンクの中身。見出しなし）を読む。 */
  static Image decodeHeaderless(byte[] data, int offset, int width, int height) throws IOException {
    return new Vp8lDecoder(data, offset).image(width, height);
  }

  private Image image(int originalWidth, int height) throws IOException {
    // 画素の配列（幅 × 高さ）を作る前に、上限を確かめる。変換や見出しの小さな画像はこれより小さい。
    ImageLimits.check(originalWidth, height);
    int width = originalWidth;
    Vp8lTransform[] transforms = new Vp8lTransform[4];
    int count = 0;
    boolean[] seen = new boolean[4];
    while (read(1) != 0) {
      Vp8lTransform transform = transform(width, height);
      if (seen[transform.type()]) {
        throw new IOException("VP8L の変換が重なっています");
      }
      seen[transform.type()] = true;
      transforms[count++] = transform;
      if (transform.type() == Vp8lTransform.COLOR_INDEXING) {
        width = Vp8lTransform.tiles(width, transform.bits());
      }
    }
    int[] pixels = pixels(width, height, true);
    for (int index = count - 1; index >= 0; index--) {
      pixels = transforms[index].inverse(pixels, height);
    }
    return new Image(originalWidth, height, pixels);
  }

  // ---- ビットを読む ----

  private int read(int count) throws IOException {
    while (bitCount < count) {
      if (position >= data.length) {
        throw new IOException("VP8L のデータが途中で終わっています");
      }
      bits |= (long) (data[position++] & 0xFF) << bitCount;
      bitCount += 8;
    }
    int value = (int) (bits & ((1L << count) - 1));
    bits >>>= count;
    bitCount -= count;
    return value;
  }

  // ---- ハフマン符号 ----

  /**
   * ハフマン符号。標準形（zlib の puff と同じ表で読む）のほか、記号が1つ（0 ビット）と、
   * 簡単な符号の2記号（1 ビットで、書かれた順に 0・1）を扱う。
   */
  private static final class Huffman {

    private final int[] counts = new int[16];
    private final int[] symbols;
    private final int single;
    private final int[] pair;

    private Huffman(int[] counts, int[] symbols, int single, int[] pair) {
      System.arraycopy(counts, 0, this.counts, 0, 16);
      this.symbols = symbols;
      this.single = single;
      this.pair = pair;
    }

    static Huffman ofSingle(int symbol) {
      return new Huffman(new int[16], new int[0], symbol, null);
    }

    static Huffman ofPair(int first, int second) {
      return new Huffman(new int[16], new int[0], -1, new int[] {first, second});
    }

    static Huffman of(int[] lengths) throws IOException {
      int[] counts = new int[16];
      int used = 0;
      int last = -1;
      for (int symbol = 0; symbol < lengths.length; symbol++) {
        if (lengths[symbol] > 15) {
          throw new IOException("VP8L のハフマン符号が正しくありません");
        }
        if (lengths[symbol] > 0) {
          used++;
          last = symbol;
          counts[lengths[symbol]]++;
        }
      }
      if (used == 0) {
        throw new IOException("VP8L のハフマン符号が空です");
      }
      if (used == 1) {
        return ofSingle(last);
      }
      int[] offsets = new int[16];
      for (int length = 2; length < 16; length++) {
        offsets[length] = offsets[length - 1] + counts[length - 1];
      }
      int[] symbols = new int[used];
      for (int symbol = 0; symbol < lengths.length; symbol++) {
        if (lengths[symbol] > 0) {
          symbols[offsets[lengths[symbol]]++] = symbol;
        }
      }
      return new Huffman(counts, symbols, -1, null);
    }

    int next(Vp8lDecoder decoder) throws IOException {
      if (single >= 0) {
        return single;
      }
      if (pair != null) {
        return pair[decoder.read(1)];
      }
      int code = 0;
      int first = 0;
      int index = 0;
      for (int length = 1; length < 16; length++) {
        code |= decoder.read(1);
        int count = counts[length];
        if (code - count < first) {
          return symbols[index + (code - first)];
        }
        index += count;
        first += count;
        first <<= 1;
        code <<= 1;
      }
      throw new IOException("VP8L のハフマン符号を読めません");
    }
  }

  private Huffman huffman(int alphabetSize) throws IOException {
    if (read(1) != 0) {
      int count = read(1) + 1;
      int firstBits = read(1) * 7 + 1;
      int first = read(firstBits);
      if (first >= alphabetSize) {
        throw new IOException("VP8L のハフマン符号が正しくありません");
      }
      if (count == 1) {
        return Huffman.ofSingle(first);
      }
      int second = read(8);
      if (second >= alphabetSize) {
        throw new IOException("VP8L のハフマン符号が正しくありません");
      }
      return Huffman.ofPair(first, second);
    }
    int codes = read(4) + 4;
    int[] codeLengthLengths = new int[CODE_LENGTH_ORDER.length];
    for (int index = 0; index < codes; index++) {
      codeLengthLengths[CODE_LENGTH_ORDER[index]] = read(3);
    }
    Huffman codeLengths = Huffman.of(codeLengthLengths);
    int[] lengths = new int[alphabetSize];
    int maxSymbol = alphabetSize;
    if (read(1) != 0) {
      int width = 2 + 2 * read(3);
      maxSymbol = read(width) + 2;
      if (maxSymbol > alphabetSize) {
        throw new IOException("VP8L の符号の長さが正しくありません");
      }
    }
    int previous = 8;
    int symbol = 0;
    while (symbol < alphabetSize && maxSymbol-- > 0) {
      int length = codeLengths.next(this);
      if (length < 16) {
        lengths[symbol++] = length;
        if (length != 0) {
          previous = length;
        }
        continue;
      }
      int repeat = read(REPEAT_BITS[length - 16]) + REPEAT_OFFSETS[length - 16];
      if (symbol + repeat > alphabetSize) {
        throw new IOException("VP8L の符号の長さが正しくありません");
      }
      int value = length == 16 ? previous : 0;
      for (int index = 0; index < repeat; index++) {
        lengths[symbol++] = value;
      }
    }
    return Huffman.of(lengths);
  }

  // ---- 画素 ----

  private int[] pixels(int width, int height, boolean topLevel) throws IOException {
    int cacheBits = 0;
    int[] cache = null;
    if (read(1) != 0) {
      cacheBits = read(4);
      if (cacheBits < 1 || cacheBits > 11) {
        throw new IOException("VP8L の色のキャッシュが正しくありません");
      }
      cache = new int[1 << cacheBits];
    }
    int metaBits = 0;
    int[] metaPixels = null;
    int groupCount = 1;
    if (topLevel && read(1) != 0) {
      metaBits = read(3) + 2;
      metaPixels = pixels(Vp8lTransform.tiles(width, metaBits), Vp8lTransform.tiles(height, metaBits), false);
      int max = 0;
      for (int pixel : metaPixels) {
        max = Math.max(max, groupIndex(pixel));
      }
      groupCount = max + 1;
    }
    Huffman[][] groups = new Huffman[groupCount][5];
    for (int group = 0; group < groupCount; group++) {
      for (int tree = 0; tree < 5; tree++) {
        int size = ALPHABET_SIZES[tree] + (tree == 0 && cacheBits > 0 ? 1 << cacheBits : 0);
        groups[group][tree] = huffman(size);
      }
    }
    int mask = metaBits == 0 ? 0 : (1 << metaBits) - 1;
    int tilesPerRow = metaBits == 0 ? 0 : Vp8lTransform.tiles(width, metaBits);
    int[] pixels = new int[width * height];
    int p = 0;
    int cached = 0;
    int x = 0;
    int y = 0;
    Huffman[] group = groups[0];
    boolean lookup = mask != 0;
    while (p < pixels.length) {
      if (lookup) {
        group = groups[groupIndex(metaPixels[tilesPerRow * (y >> metaBits) + (x >> metaBits)])];
      }
      int green = group[0].next(this);
      if (green < 256) {
        int red = group[1].next(this);
        int blue = group[2].next(this);
        int alpha = group[3].next(this);
        pixels[p++] = (alpha << 24) | (red << 16) | (green << 8) | blue;
        if (++x == width) {
          x = 0;
          y++;
        }
        lookup = mask != 0 && (x & mask) == 0;
      } else if (green < 256 + 24) {
        int length = lz77(green - 256);
        int distance = distance(width, lz77(group[4].next(this)));
        int end = p + length;
        int q = p - distance;
        if (q < 0 || end > pixels.length) {
          throw new IOException("VP8L の LZ77 の値が正しくありません");
        }
        for (; p < end; p++, q++) {
          pixels[p] = pixels[q];
        }
        x += length;
        while (x >= width) {
          x -= width;
          y++;
        }
        lookup = mask != 0;
      } else {
        if (cache == null) {
          throw new IOException("VP8L の色のキャッシュが正しくありません");
        }
        for (; cached < p; cached++) {
          cache[(pixels[cached] * COLOR_CACHE_MULTIPLIER) >>> (32 - cacheBits)] = pixels[cached];
        }
        int index = green - 256 - 24;
        if (index >= cache.length) {
          throw new IOException("VP8L の色のキャッシュの番号が正しくありません");
        }
        pixels[p++] = cache[index];
        if (++x == width) {
          x = 0;
          y++;
        }
        lookup = mask != 0 && (x & mask) == 0;
      }
    }
    return pixels;
  }

  /** 符号の組の番号（見出しの小さな画像の R と G の2バイト）。 */
  private static int groupIndex(int pixel) {
    return (pixel >>> 8) & 0xFFFF;
  }

  private int lz77(int symbol) throws IOException {
    if (symbol < 4) {
      return symbol + 1;
    }
    int extra = (symbol - 2) >> 1;
    int offset = (2 + (symbol & 1)) << extra;
    return offset + read(extra) + 1;
  }

  private static int distance(int width, int code) {
    if (code > DISTANCE_MAP.length) {
      return code - DISTANCE_MAP.length;
    }
    int mapped = DISTANCE_MAP[code - 1];
    int d = (mapped >> 4) * width + 8 - (mapped & 0xf);
    return Math.max(d, 1);
  }

  // ---- 変換 ----

  private Vp8lTransform transform(int width, int height) throws IOException {
    int type = read(2);
    switch (type) {
      case Vp8lTransform.PREDICTOR, Vp8lTransform.CROSS_COLOR -> {
        int bits = read(3) + 2;
        int[] tiles = pixels(Vp8lTransform.tiles(width, bits), Vp8lTransform.tiles(height, bits), false);
        return new Vp8lTransform(type, width, bits, tiles);
      }
      case Vp8lTransform.SUBTRACT_GREEN -> {
        return new Vp8lTransform(type, width, 0, null);
      }
      default -> {
        int colors = read(8) + 1;
        int bits = colors <= 2 ? 3 : colors <= 4 ? 2 : colors <= 16 ? 1 : 0;
        return new Vp8lTransform(type, width, bits, Vp8lTransform.palette(pixels(colors, 1, false)));
      }
    }
  }
}
