package dev.paperloom.pdf.image;

import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.DataBufferInt;
import java.awt.image.DirectColorModel;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * WebP の画像を読む。非可逆（VP8）・可逆（VP8L）・拡張形式（VP8X。透明度の ALPH を含む）に対応する。
 * アニメーションは扱わない。
 *
 * <p>復号の手順は Go の golang.org/x/image（BSD ライセンス）を移植した。非可逆の色の変換は libwebp と同じ
 * 「なめらかな拡大」と整数の式を使うので、libwebp で読んだときと同じ画素になる。
 */
public final class WebpDecoder {

  private static final int ALPHA_MASK = 0xFF000000;
  private static final int RED_MASK = 0xFF0000;
  private static final int GREEN_MASK = 0xFF00;
  private static final int BLUE_MASK = 0xFF;

  private WebpDecoder() {}

  public static boolean isWebp(byte[] data) {
    return data.length >= 12
        && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
        && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P';
  }

  public static BufferedImage decode(byte[] data) throws IOException {
    if (!isWebp(data)) {
      throw new IOException("WebP ではありません");
    }
    // 長さは符号なし 32 ビット。int のまま足すと 2GB 近い値で桁があふれ、範囲の確かめを素通りする。
    int end = (int) Math.min(data.length, 8 + unsignedLittleEndian(data, 4));
    int position = 12;
    boolean extended = false;
    boolean wantAlpha = false;
    int canvasWidth = 0;
    int canvasHeight = 0;
    int alphaBody = -1;
    int alphaLength = 0;
    while (position + 8 <= end) {
      String id = new String(data, position, 4, StandardCharsets.US_ASCII);
      long length = unsignedLittleEndian(data, position + 4);
      int body = position + 8;
      if (length > end - body) {
        throw new IOException("WebP のデータが途中で終わっています");
      }
      switch (id) {
        case "VP8X" -> {
          if (length < 10) {
            throw new IOException("WebP の見出しが正しくありません");
          }
          int flags = data[body] & 0xFF;
          if ((flags & 0x02) != 0) {
            throw new IOException("アニメーションの WebP は読めません");
          }
          extended = true;
          wantAlpha = (flags & 0x10) != 0;
          canvasWidth = littleEndian(data, body + 4, 3) + 1;
          canvasHeight = littleEndian(data, body + 7, 3) + 1;
          // 見出しの大きさ（1辺 1600 万画素まで書ける）で透明度の配列を作る前に、上限を確かめる。
          ImageLimits.check(canvasWidth, canvasHeight);
        }
        case "ALPH" -> {
          // 透明度は、画像のチャンクを読んで大きさが見出しと合うと分かってから読む（場所だけを覚えておく）。
          if (wantAlpha && length > 0) {
            alphaBody = body;
            alphaLength = (int) length;
          }
        }
        case "VP8L" -> {
          Vp8lDecoder.Image image = Vp8lDecoder.decode(data, body);
          checkCanvas(extended, canvasWidth, canvasHeight, image.width(), image.height());
          return toImage(image.width(), image.height(), image.pixels());
        }
        case "VP8 " -> {
          Vp8Decoder.Frame frame = Vp8Decoder.decode(data, body, (int) length);
          checkCanvas(extended, canvasWidth, canvasHeight, frame.width(), frame.height());
          byte[] alpha = alphaBody < 0 ? null : alpha(data, alphaBody, alphaLength, frame.width(), frame.height());
          return toImage(frame.width(), frame.height(), YuvConverter.toArgb(frame, alpha));
        }
        default -> {
          // ICCP・EXIF・XMP などは読み飛ばす。
        }
      }
      position = body + (int) length + (int) (length & 1);
    }
    throw new IOException("WebP に画像がありません");
  }

  private static void checkCanvas(boolean extended, int canvasWidth, int canvasHeight, int width, int height)
      throws IOException {
    if (extended && (canvasWidth != width || canvasHeight != height)) {
      throw new IOException("WebP の大きさが見出しと合いません");
    }
  }

  private static long unsignedLittleEndian(byte[] data, int offset) {
    return littleEndian(data, offset, 4) & 0xFFFF_FFFFL;
  }

  private static int littleEndian(byte[] data, int offset, int count) {
    int value = 0;
    for (int i = count - 1; i >= 0; i--) {
      value = (value << 8) | (data[offset + i] & 0xFF);
    }
    return value;
  }

  /** ALPH チャンクの中身を、幅 × 高さの透明度（0〜255）にする。 */
  private static byte[] alpha(byte[] data, int body, int length, int width, int height) throws IOException {
    int header = data[body] & 0xFF;
    int compression = header & 0x03;
    int filter = (header >> 2) & 0x03;
    byte[] alpha = new byte[width * height];
    if (compression == 0) {
      if (length - 1 < alpha.length) {
        throw new IOException("WebP の透明度が途中で終わっています");
      }
      System.arraycopy(data, body + 1, alpha, 0, alpha.length);
    } else if (compression == 1) {
      int[] pixels = Vp8lDecoder.decodeHeaderless(data, body + 1, width, height).pixels();
      for (int i = 0; i < alpha.length; i++) {
        alpha[i] = (byte) (pixels[i] >>> 8);
      }
    } else {
      throw new IOException("WebP の透明度の圧縮方式が正しくありません");
    }
    unfilter(alpha, width, filter);
    return alpha;
  }

  private static void unfilter(byte[] alpha, int stride, int filter) {
    if (filter == 0 || alpha.length == 0) {
      return;
    }
    for (int i = 1; i < stride; i++) {
      alpha[i] += alpha[i - 1];
    }
    for (int row = stride; row < alpha.length; row += stride) {
      alpha[row] += alpha[row - stride];
      for (int j = 1; j < stride; j++) {
        int i = row + j;
        switch (filter) {
          case 1 -> alpha[i] += alpha[i - 1];
          case 2 -> alpha[i] += alpha[i - stride];
          default -> {
            int c = alpha[i - stride - 1] & 0xFF;
            int b = alpha[i - stride] & 0xFF;
            int a = alpha[i - 1] & 0xFF;
            alpha[i] += (byte) Math.max(0, Math.min(255, a + b - c));
          }
        }
      }
    }
  }

  /** 画素の配列を写さずに画像にする（大きな画像で、同じ画素を2つ持ってメモリを倍使わないように）。 */
  private static BufferedImage toImage(int width, int height, int[] argb) {
    ColorModel model = isOpaque(argb) ? new DirectColorModel(24, RED_MASK, GREEN_MASK, BLUE_MASK) : ColorModel.getRGBdefault();
    int[] masks = model.hasAlpha() ? new int[] {RED_MASK, GREEN_MASK, BLUE_MASK, ALPHA_MASK} : new int[] {RED_MASK, GREEN_MASK, BLUE_MASK};
    WritableRaster raster =
        Raster.createPackedRaster(new DataBufferInt(argb, argb.length), width, height, width, masks, null);
    return new BufferedImage(model, raster, false, null);
  }

  private static boolean isOpaque(int[] argb) {
    for (int pixel : argb) {
      if ((pixel & ALPHA_MASK) != ALPHA_MASK) {
        return false;
      }
    }
    return true;
  }
}
