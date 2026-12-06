package dev.paperloom.pdf.image;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * 読み込む画像の大きさの上限。画像は帳票定義や印字データから差し替えられるので、数十バイトの見出しで
 * 「数万画素四方」と書いた画像でも、画素の配列を作る前に断る（作ってからでは、メモリが足りずにサーバごと止まる）。
 *
 * <p>大きさの掛け算は long で行う（int では 46341 画素四方で桁があふれ、上限を素通りする）。
 */
public final class ImageLimits {

  /** 1辺の上限（画素）。WebP の可逆圧縮（VP8L）で書ける最大の大きさに合わせた。 */
  public static final int MAX_SIDE = 16_384;

  /**
   * 画素の数の上限。A4 の全面を 600dpi で描く画像（約 3500 万画素）が収まる大きさにした。
   * これより細かい画像は印刷の品質に効かず、1枚で数百 MB のメモリを使う。
   */
  public static final long MAX_PIXELS = 40_000_000L;

  private ImageLimits() {}

  /**
   * 画像の大きさが上限の中にあるか確かめる。
   *
   * @throws IOException 大きさが 0 以下か、上限を超えるとき
   */
  public static void check(long width, long height) throws IOException {
    if (width <= 0 || height <= 0) {
      throw new IOException("画像の大きさが正しくありません（" + width + "×" + height + " 画素）");
    }
    if (width > MAX_SIDE || height > MAX_SIDE || width * height > MAX_PIXELS) {
      throw new IOException(
          "画像が大きすぎます（" + width + "×" + height + " 画素。1辺 " + MAX_SIDE + " 画素・" + MAX_PIXELS + " 画素まで）");
    }
  }

  /**
   * PNG・JPEG など、Java の画像の読み込み（ImageIO）で読める画像の見出しから大きさを読み、上限を確かめる。
   * 画素は読まない。PDFBox は画像を取り込むときに画素の配列を作るので、その前に呼ぶ。
   *
   * @throws IOException 形式が分からない、見出しを読めない、または大きさが上限を超えるとき
   */
  public static void checkEncoded(byte[] data) throws IOException {
    // ImageIO の既定は、読み込みの途中を一時ファイルに置く。メモリ上のバイト列なので、メモリだけで読む。
    try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
      Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
      if (!readers.hasNext()) {
        throw new IOException("画像の形式が分かりません");
      }
      ImageReader reader = readers.next();
      try {
        reader.setInput(input, true, true);
        check(reader.getWidth(0), reader.getHeight(0));
      } catch (RuntimeException error) {
        // 壊れた見出しで読み込み側が実行時例外を投げることがある。読めない画像として扱う。
        throw new IOException("画像の見出しを読めません：" + error.getMessage(), error);
      } finally {
        reader.dispose();
      }
    }
  }
}
