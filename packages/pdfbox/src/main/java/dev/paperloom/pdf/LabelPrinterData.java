package dev.paperloom.pdf;

import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * PDF を、PDF を印刷できないラベルプリンタの言語（SATO の SBPL、Zebra の ZPL）のデータにする
 * （docs/adr/0008-label-printer-languages.md）。
 *
 * <p>ページをプリンタの解像度の白黒の画像にし、その画像を描く命令だけでデータを作る。文字やバーコードを
 * プリンタの内蔵の書体・バーコードに置き換えないので、ブラウザ・PDF と同じ見た目のまま印刷できる。
 * 1ページを1枚のラベルにし、ラベルの幅と長さはページの大きさから決める。
 *
 * <p>作ったデータは、{@code paperloom-print} の Raw（{@code socket://}）か LPR でそのまま送る。
 *
 * <pre>{@code
 * byte[] pdf = renderer.render(definition, records);
 * byte[] sbpl = LabelPrinterData.create(pdf, LabelPrinterData.Language.SBPL, 203, 1);
 * NetworkPrinter.of("socket://192.0.2.10").print(PrintDocument.of(sbpl, PrintDocument.FORMAT_RAW));
 * }</pre>
 */
public final class LabelPrinterData {

  /** プリンタの言語。 */
  public enum Language {
    /** SATO の SBPL。画像は図形の命令（{@code GB}：2進）で描く。 */
    SBPL,
    /** Zebra の ZPL。画像は {@code ^GFA}（16進の文字と ZPL の圧縮）で描く。 */
    ZPL
  }

  /**
   * 白黒に分けるしきい値（0〜255 の灰色で、これより暗い画素を黒にする）。ディザをかけないのは、バーコードと
   * 細い線の縁がぼけて、読み取りが落ちるため。
   */
  static final int THRESHOLD = 128;

  /** 部数の上限。SBPL の {@code Q} と ZPL の {@code ^PQ} のどちらでも送れる範囲にする。 */
  static final int MAX_COPIES = 99_999;

  /** SBPL のラベルの大きさ（{@code A1}）は4桁のドットで書く。 */
  static final int SBPL_MAX_DOTS = 9_999;

  /** SBPL の図形の命令の横（バイト）と縦（8ドットの段）は3桁で書く。 */
  static final int SBPL_MAX_BLOCKS = 999;

  /** ZPL のラベルの幅（{@code ^PW}）と長さ（{@code ^LL}）の上限（ドット）。 */
  static final int ZPL_MAX_DOTS = 32_000;

  private static final byte STX = 0x02;
  private static final byte ETX = 0x03;
  private static final byte ESC = 0x1B;

  private LabelPrinterData() {}

  /**
   * PDF の全ページを、その言語のデータにする。
   *
   * @param dpi プリンタの解像度（203・300・600 など）。既定の値は持たない。違う解像度のデータを送ると、ラベルが
   *     伸び縮みして誤った物になるため
   * @param copies 1ページ（1枚のラベル）ごとの部数（1〜99999）
   * @throws IllegalArgumentException 解像度・部数が範囲の外か、ページがその言語で描ける大きさを超えるとき
   */
  public static byte[] create(byte[] pdf, Language language, int dpi, int copies) {
    if (copies < 1 || copies > MAX_COPIES) {
      throw new IllegalArgumentException("部数は 1〜" + MAX_COPIES + " にしてください");
    }
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    PdfImages.renderEach(
        pdf,
        dpi,
        PdfImages.Color.GRAY,
        image -> {
          Bitmap bitmap = Bitmap.of(image);
          switch (language) {
            case SBPL -> writeSbpl(bitmap, copies, output);
            case ZPL -> writeZpl(bitmap, copies, output);
          }
        });
    return output.toByteArray();
  }

  /**
   * SBPL の1枚。{@code A1} でラベルの大きさを伝え、左上（{@code V}・{@code H} が 1）から画像を描く。
   * 図形の命令は縦を8ドットの段で数えるので、画像の下を白で8の倍数まで埋める（ラベルの外は印字されない）。
   */
  static void writeSbpl(Bitmap bitmap, int copies, ByteArrayOutputStream output) {
    int blocks = (bitmap.height() + 7) / 8;
    if (bitmap.width() > SBPL_MAX_DOTS
        || bitmap.height() > SBPL_MAX_DOTS
        || bitmap.bytesPerRow() > SBPL_MAX_BLOCKS
        || blocks > SBPL_MAX_BLOCKS) {
      throw new IllegalArgumentException(
          "ページが大きすぎて SBPL で描けません（" + bitmap.width() + "×" + bitmap.height() + " ドット）");
    }
    output.write(STX);
    command(output, "A");
    command(output, "A1" + digits(bitmap.height(), 4) + digits(bitmap.width(), 4));
    command(output, "V0001");
    command(output, "H0001");
    command(output, "GB" + digits(bitmap.bytesPerRow(), 3) + digits(blocks, 3));
    output.writeBytes(bitmap.rows());
    output.writeBytes(new byte[(blocks * 8 - bitmap.height()) * bitmap.bytesPerRow()]);
    command(output, "Q" + copies);
    command(output, "Z");
    output.write(ETX);
  }

  /** ZPL の1枚。{@code ^PW}・{@code ^LL} でラベルの大きさを伝え、原点から {@code ^GFA} で画像を描く。 */
  static void writeZpl(Bitmap bitmap, int copies, ByteArrayOutputStream output) {
    if (bitmap.width() > ZPL_MAX_DOTS || bitmap.height() > ZPL_MAX_DOTS) {
      throw new IllegalArgumentException(
          "ページが大きすぎて ZPL で描けません（" + bitmap.width() + "×" + bitmap.height() + " ドット）");
    }
    int total = bitmap.bytesPerRow() * bitmap.height();
    String text =
        "^XA\n^PW"
            + bitmap.width()
            + "\n^LL"
            + bitmap.height()
            + "\n^LH0,0\n^FO0,0^GFA,"
            + total
            + ","
            + total
            + ","
            + bitmap.bytesPerRow()
            + ","
            + zplHex(bitmap)
            + "^FS\n^PQ"
            + copies
            + "\n^XZ\n";
    output.writeBytes(text.getBytes(StandardCharsets.US_ASCII));
  }

  /**
   * ZPL の16進の画像のデータを、ZPL の圧縮（同じ文字の繰り返しの数・行の残りを 0 か 1 で埋める・前の行と同じ）で書く。
   * 帳票のラベルは白い所が多いので、16進のままの数分の1になる。
   */
  static String zplHex(Bitmap bitmap) {
    StringBuilder result = new StringBuilder();
    String previous = null;
    for (int y = 0; y < bitmap.height(); y++) {
      String row = hexRow(bitmap, y);
      if (row.equals(previous)) {
        result.append(':');
        continue;
      }
      previous = row;
      int end = row.length();
      char fill = 0;
      if (row.charAt(end - 1) == '0' || row.charAt(end - 1) == 'F') {
        char last = row.charAt(end - 1);
        while (end > 0 && row.charAt(end - 1) == last) {
          end--;
        }
        fill = last == '0' ? ',' : '!';
      }
      for (int start = 0; start < end; ) {
        char character = row.charAt(start);
        int run = 1;
        while (start + run < end && row.charAt(start + run) == character) {
          run++;
        }
        result.append(zplRun(character, run));
        start += run;
      }
      if (fill != 0) {
        result.append(fill);
      }
    }
    return result.toString();
  }

  /**
   * 同じ文字の繰り返しを、ZPL の数の文字（G〜Y が 1〜19、g〜z が 20〜400 の 20 刻み）と文字で書く。1文字なら
   * そのまま書く。
   */
  static String zplRun(char character, int run) {
    StringBuilder result = new StringBuilder();
    int remaining = run;
    while (remaining > 0) {
      int count = Math.min(remaining, 419);
      remaining -= count;
      if (count == 1) {
        result.append(character);
        continue;
      }
      int twenties = count / 20;
      int ones = count % 20;
      if (twenties > 0) {
        result.append((char) ('f' + twenties));
      }
      if (ones > 0) {
        result.append((char) ('F' + ones));
      }
      result.append(character);
    }
    return result.toString();
  }

  private static String hexRow(Bitmap bitmap, int y) {
    StringBuilder row = new StringBuilder(bitmap.bytesPerRow() * 2);
    int offset = y * bitmap.bytesPerRow();
    for (int x = 0; x < bitmap.bytesPerRow(); x++) {
      int value = bitmap.rows()[offset + x] & 0xFF;
      row.append(Character.toUpperCase(Character.forDigit(value >> 4, 16)));
      row.append(Character.toUpperCase(Character.forDigit(value & 0xF, 16)));
    }
    return row.toString();
  }

  private static void command(ByteArrayOutputStream output, String command) {
    output.write(ESC);
    output.writeBytes(command.getBytes(StandardCharsets.US_ASCII));
  }

  private static String digits(int value, int width) {
    String text = Integer.toString(value);
    return "0".repeat(width - text.length()) + text;
  }

  /**
   * 白黒の画像。1行を8ドットずつのバイトにし、上の行から並べる。1 が黒（印字する）で、行の右の余りのビットは 0。
   *
   * @param width 幅（ドット）
   * @param height 高さ（ドット）
   * @param bytesPerRow 1行のバイトの数
   * @param rows 全行のバイト
   */
  record Bitmap(int width, int height, int bytesPerRow, byte[] rows) {

    /** 灰色の画像を、しきい値で白黒にする。 */
    static Bitmap of(BufferedImage image) {
      int width = image.getWidth();
      int height = image.getHeight();
      int bytesPerRow = (width + 7) / 8;
      byte[] rows = new byte[bytesPerRow * height];
      Raster raster = image.getRaster();
      int[] gray = new int[width];
      for (int y = 0; y < height; y++) {
        raster.getSamples(0, y, width, 1, 0, gray);
        for (int x = 0; x < width; x++) {
          if (gray[x] < THRESHOLD) {
            rows[y * bytesPerRow + x / 8] |= (byte) (0x80 >> (x % 8));
          }
        }
      }
      return new Bitmap(width, height, bytesPerRow, rows);
    }

    /** 黒か（テスト用）。 */
    boolean black(int x, int y) {
      return (rows[y * bytesPerRow + x / 8] & (0x80 >> (x % 8))) != 0;
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof Bitmap bitmap
          && width == bitmap.width
          && height == bitmap.height
          && Arrays.equals(rows, bitmap.rows);
    }

    @Override
    public int hashCode() {
      return 31 * (31 * width + height) + Arrays.hashCode(rows);
    }

    @Override
    public String toString() {
      return "Bitmap[" + width + "×" + height + "]";
    }
  }
}
