package dev.paperloom.pdf.image;

/**
 * JPEG の EXIF の向き（Orientation。TIFF のタグ 0x0112）を読む。
 *
 * <p>ブラウザの img は向きを直して描くので、Java も直さないと同じ写真が横倒しになる。値は 1〜8
 * （1 は直さない、2 左右反転、3 180 度、4 上下反転、5 転置、6 時計回りに 90 度、7 反転して 270 度、8 反時計回りに 90 度）。
 * 写真は外から差し替えられるデータなので、壊れていても例外にせず 1（直さない）を返す。
 * 向きだけのために画像の読み込みの部品を足すほどの仕様ではない（数十行）ので、自前で読む。
 */
public final class ExifOrientation {

  private ExifOrientation() {}

  /** JPEG でない、EXIF がない、読めない、範囲外のときは 1。 */
  public static int read(byte[] jpeg) {
    try {
      return find(jpeg);
    } catch (RuntimeException error) {
      return 1;
    }
  }

  private static int find(byte[] data) {
    if (data.length < 4 || (data[0] & 0xFF) != 0xFF || (data[1] & 0xFF) != 0xD8) {
      return 1;
    }
    int position = 2;
    while (position + 4 <= data.length) {
      if ((data[position] & 0xFF) != 0xFF) {
        return 1;
      }
      int marker = data[position + 1] & 0xFF;
      if (marker == 0xFF) {
        position++; // 埋め草の 0xFF
        continue;
      }
      // 画像のデータ（SOS）や終わりまで来たら、APP1 はもうない。
      if (marker == 0xDA || marker == 0xD9) {
        return 1;
      }
      int length = ((data[position + 2] & 0xFF) << 8) | (data[position + 3] & 0xFF);
      if (length < 2) {
        return 1;
      }
      int body = position + 4;
      int end = position + 2 + length;
      if (end > data.length) {
        return 1;
      }
      if (marker == 0xE1 && end - body >= 6 && isExifHeader(data, body)) {
        return orientationIn(data, body + 6, end);
      }
      position = end;
    }
    return 1;
  }

  private static boolean isExifHeader(byte[] data, int at) {
    return data[at] == 'E' && data[at + 1] == 'x' && data[at + 2] == 'i' && data[at + 3] == 'f' && data[at + 4] == 0 && data[at + 5] == 0;
  }

  /** TIFF の見出し（バイト順・42・最初の IFD の位置）から、最初の IFD の項目を順に見る。 */
  private static int orientationIn(byte[] data, int tiff, int end) {
    if (end - tiff < 8) {
      return 1;
    }
    boolean little;
    if (data[tiff] == 'I' && data[tiff + 1] == 'I') {
      little = true;
    } else if (data[tiff] == 'M' && data[tiff + 1] == 'M') {
      little = false;
    } else {
      return 1;
    }
    if (u16(data, tiff + 2, little) != 42) {
      return 1;
    }
    long ifd = tiff + (u32(data, tiff + 4, little) & 0xFFFFFFFFL);
    if (ifd + 2 > end) {
      return 1;
    }
    int count = u16(data, (int) ifd, little);
    for (int i = 0; i < count; i++) {
      long entry = ifd + 2 + 12L * i;
      if (entry + 12 > end) {
        return 1;
      }
      if (u16(data, (int) entry, little) == 0x0112) {
        // 型 3（SHORT）・数 1。値は項目の中に入っている。
        if (u16(data, (int) entry + 2, little) != 3 || u32(data, (int) entry + 4, little) != 1) {
          return 1;
        }
        int value = u16(data, (int) entry + 8, little);
        return value >= 1 && value <= 8 ? value : 1;
      }
    }
    return 1;
  }

  private static int u16(byte[] data, int at, boolean little) {
    int a = data[at] & 0xFF;
    int b = data[at + 1] & 0xFF;
    return little ? (b << 8) | a : (a << 8) | b;
  }

  private static int u32(byte[] data, int at, boolean little) {
    return little
        ? (u16(data, at + 2, true) << 16) | u16(data, at, true)
        : (u16(data, at, false) << 16) | u16(data, at + 2, false);
  }
}
