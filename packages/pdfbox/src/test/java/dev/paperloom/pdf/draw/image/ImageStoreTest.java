package dev.paperloom.pdf.draw.image;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;

/**
 * 画像の読み込み。読めない画像・上限を超える画像は、例外で帳票を止めずに null（描く側は「画像なし」の印）にする。
 */
class ImageStoreTest {

  private static final Duration LIMIT = Duration.ofSeconds(30);

  @Test
  void 読める画像は使える() throws IOException {
    assertNotNull(picture("a.png", png(4, 3)));
    assertNotNull(picture("a.jpg", jpeg(4, 3)));
    assertNotNull(picture("a.svg", "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\"><rect width=\"5\" height=\"5\"/></svg>".getBytes(StandardCharsets.UTF_8)));
  }

  @Test
  void 描く途中で誤りになる_SVG_は読み込みのときに画像なしにする() {
    // 10 個ずつ 7 段に参照する SVG。以前は読み込みを通り、描くときに帳票全体を止めていた（または 1GB 近い PDF を作っていた）。
    StringBuilder defs = new StringBuilder("<defs><rect id=\"l0\" width=\"1\" height=\"1\"/>");
    for (int level = 1; level <= 7; level++) {
      defs.append("<g id=\"l").append(level).append("\">");
      for (int copy = 0; copy < 10; copy++) {
        defs.append("<use href=\"#l").append(level - 1).append("\"/>");
      }
      defs.append("</g>");
    }
    byte[] svg =
        ("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\">" + defs + "</defs><use href=\"#l7\"/></svg>")
            .getBytes(StandardCharsets.UTF_8);
    assertTimeoutPreemptively(LIMIT, () -> assertNull(picture("bomb.svg", svg)));
  }

  @Test
  void 一辺が上限を超える_PNG_は画像なしにする() throws IOException {
    assertNull(picture("wide.png", png(16_385, 1)));
  }

  @Test
  void 画素の数が上限を超える_PNG_は画素を読む前に画像なしにする() throws IOException {
    // 6400 × 6400 = 4096 万画素（上限は 4000 万画素）。
    byte[] data = png(6_400, 6_400);
    assertTimeoutPreemptively(LIMIT, () -> assertNull(picture("large.png", data)));
  }

  @Test
  void 一辺が上限を超える_JPEG_は画像なしにする() throws IOException {
    assertNull(picture("wide.jpg", jpeg(16_385, 8)));
  }

  private static Picture picture(String src, byte[] data) {
    return new ImageStore(new PDDocument(), null, path -> data).picture(src);
  }

  /** 灰色 8 ビットの PNG。行ごとに圧縮して書くので、大きな画像でも画素の配列を作らない。 */
  private static byte[] png(int width, int height) throws IOException {
    ByteArrayOutputStream file = new ByteArrayOutputStream();
    file.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'});
    ByteArrayOutputStream header = new ByteArrayOutputStream();
    DataOutputStream headerData = new DataOutputStream(header);
    headerData.writeInt(width);
    headerData.writeInt(height);
    headerData.write(new byte[] {8, 0, 0, 0, 0});
    chunk(file, "IHDR", header.toByteArray());
    ByteArrayOutputStream compressed = new ByteArrayOutputStream();
    try (DeflaterOutputStream deflater = new DeflaterOutputStream(compressed)) {
      byte[] row = new byte[width + 1];
      for (int y = 0; y < height; y++) {
        deflater.write(row);
      }
    }
    chunk(file, "IDAT", compressed.toByteArray());
    chunk(file, "IEND", new byte[0]);
    return file.toByteArray();
  }

  private static void chunk(ByteArrayOutputStream file, String type, byte[] data) throws IOException {
    DataOutputStream out = new DataOutputStream(file);
    out.writeInt(data.length);
    byte[] name = type.getBytes(StandardCharsets.US_ASCII);
    out.write(name);
    out.write(data);
    CRC32 crc = new CRC32();
    crc.update(name);
    crc.update(data);
    out.writeInt((int) crc.getValue());
  }

  private static byte[] jpeg(int width, int height) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", out);
    return out.toByteArray();
  }
}
