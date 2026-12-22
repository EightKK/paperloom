package dev.paperloom.pdf.image;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/**
 * WebP の読み込みの上限と、壊れた見出しの扱い。どれも小さな見出しだけで作り、上限を超える大きさは
 * 画素の配列を作る前に断ることを確かめる。
 */
class WebpDecoderTest {

  private static final Duration LIMIT = Duration.ofSeconds(30);

  /** 16×16 の非可逆（VP8）の画像（LibraryCheck と同じもの）。 */
  private static final byte[] LOSSY =
      Base64.getDecoder()
          .decode("UklGRj4AAABXRUJQVlA4IDIAAADQAQCdASoQABAAAMASJaACdLoB+AADsAD+98Rf/0Yfww/hh/jB//aln7Us/aln/aYgAA==");

  @Test
  void 画素の数が上限を超える非可逆の画像は断る() {
    // VP8 の1辺は 16383 までなので、上限を超えるのは画素の数。6400 × 6400 = 4096 万画素。
    byte[] data = riff(chunk("VP8 ", vp8Header(6_400, 6_400)));
    IOException error = assertTimeoutPreemptively(LIMIT, () -> assertThrows(IOException.class, () -> WebpDecoder.decode(data)));
    assertTrue(error.getMessage().contains("大きすぎます"), error.getMessage());
  }

  @Test
  void 画素の数が上限を超える可逆の画像は断る() {
    byte[] data = riff(chunk("VP8L", vp8lHeader(6_400, 6_400)));
    IOException error = assertTimeoutPreemptively(LIMIT, () -> assertThrows(IOException.class, () -> WebpDecoder.decode(data)));
    assertTrue(error.getMessage().contains("大きすぎます"), error.getMessage());
  }

  @Test
  void 拡張形式の見出しの大きさが上限を超えれば透明度を読む前に断る() {
    // 以前は見出しの大きさ（4 万 × 4 万）で透明度の配列（1.6GB）を作ってから、画像を確かめていた。
    byte[] data = riff(vp8x(7_000, 7_000), chunk("ALPH", new byte[] {0}));
    IOException error = assertTimeoutPreemptively(LIMIT, () -> assertThrows(IOException.class, () -> WebpDecoder.decode(data)));
    assertTrue(error.getMessage().contains("大きすぎます"), error.getMessage());
  }

  @Test
  void 透明度は画像の大きさを確かめてから読む() {
    // 見出し（32×32）と画像（16×16）が合わない。透明度のチャンク（圧縮方式が正しくない）より先に、大きさの誤りを知らせる。
    byte[] data = riff(vp8x(32, 32), chunk("ALPH", new byte[] {0x03}), lossyChunk());
    IOException error = assertThrows(IOException.class, () -> WebpDecoder.decode(data));
    assertTrue(error.getMessage().contains("見出しと合いません"), error.getMessage());
  }

  @Test
  void 透明度のある非可逆の画像を読む() throws IOException {
    byte[] alpha = new byte[1 + 16 * 16];
    Arrays.fill(alpha, 1, alpha.length, (byte) 0x80);
    BufferedImage image = WebpDecoder.decode(riff(vp8x(16, 16), chunk("ALPH", alpha), lossyChunk()));
    assertEquals(0x80, image.getRGB(8, 8) >>> 24);
    assertEquals(0xc72825, image.getRGB(8, 8) & 0xFFFFFF);
  }

  @Test
  void チャンクの長さが桁あふれする値でも読み込みの誤りにする() {
    byte[] data = riff(chunkWithLength("XXXX", 0x7FFF_FFF0, new byte[8]));
    assertThrows(IOException.class, () -> WebpDecoder.decode(data));
  }

  @Test
  void RIFF_の長さが桁あふれする値でも読み込みの誤りにする() {
    byte[] data = riff(chunk("XXXX", new byte[4]));
    data[4] = (byte) 0xFF;
    data[5] = (byte) 0xFF;
    data[6] = (byte) 0xFF;
    data[7] = (byte) 0x7F;
    assertThrows(IOException.class, () -> WebpDecoder.decode(data));
  }

  @Test
  void 可逆の画像は1画素を4バイトほどで読む() throws IOException {
    // 以前は1画素に 24 バイト使い、A4 600dpi（ImageLimits が許す大きさ）の数十バイトの画像がメモリを使い果たして、
    // 画像だけでなく帳票全体が OutOfMemoryError で止まっていた。空きメモリの量に左右されないよう、確保した量で確かめる。
    byte[] data = riff(chunk("VP8L", vp8lHeader(1_000, 1_000)));
    ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    long before = threads.getCurrentThreadAllocatedBytes();
    WebpDecoder.decode(data);
    long bytesPerPixel = (threads.getCurrentThreadAllocatedBytes() - before) / (1_000 * 1_000);
    assertTrue(bytesPerPixel < 6, bytesPerPixel + " バイト/画素");
  }

  // ---- 見出しを作る ----

  /** VP8 のキーフレームの見出しと、中身が 0 の短い第1区画。 */
  private static byte[] vp8Header(int width, int height) {
    int firstLength = 8;
    int tag = (1 << 4) | (firstLength << 5);
    byte[] frame = new byte[10 + firstLength];
    frame[0] = (byte) tag;
    frame[1] = (byte) (tag >> 8);
    frame[2] = (byte) (tag >> 16);
    frame[3] = (byte) 0x9d;
    frame[4] = 0x01;
    frame[5] = 0x2a;
    frame[6] = (byte) width;
    frame[7] = (byte) (width >> 8);
    frame[8] = (byte) height;
    frame[9] = (byte) (height >> 8);
    return frame;
  }

  /** VP8L の見出しと、変換・色のキャッシュなしで、5つの符号がどれも記号1つ（0 ビット）の画素のデータ。 */
  private static byte[] vp8lHeader(int width, int height) {
    BitWriter bits = new BitWriter();
    bits.put(0x2f, 8);
    bits.put(width - 1, 14);
    bits.put(height - 1, 14);
    bits.put(0, 1);
    bits.put(0, 3);
    bits.put(0, 1);
    bits.put(0, 1);
    bits.put(0, 1);
    for (int tree = 0; tree < 5; tree++) {
      bits.put(1, 1);
      bits.put(0, 1);
      bits.put(0, 1);
      bits.put(0, 1);
    }
    return bits.bytes();
  }

  private static byte[] vp8x(int width, int height) {
    byte[] body = new byte[10];
    body[0] = 0x10;
    body[4] = (byte) (width - 1);
    body[5] = (byte) ((width - 1) >> 8);
    body[6] = (byte) ((width - 1) >> 16);
    body[7] = (byte) (height - 1);
    body[8] = (byte) ((height - 1) >> 8);
    body[9] = (byte) ((height - 1) >> 16);
    return chunk("VP8X", body);
  }

  private static byte[] lossyChunk() {
    return Arrays.copyOfRange(LOSSY, 12, LOSSY.length);
  }

  private static byte[] chunk(String id, byte[] data) {
    return chunkWithLength(id, data.length, data);
  }

  private static byte[] chunkWithLength(String id, int length, byte[] data) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.writeBytes(id.getBytes(StandardCharsets.US_ASCII));
    out.writeBytes(littleEndian(length));
    out.writeBytes(data);
    if ((data.length & 1) == 1) {
      out.write(0);
    }
    return out.toByteArray();
  }

  private static byte[] riff(byte[]... chunks) {
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    body.writeBytes("WEBP".getBytes(StandardCharsets.US_ASCII));
    for (byte[] chunk : chunks) {
      body.writeBytes(chunk);
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.writeBytes("RIFF".getBytes(StandardCharsets.US_ASCII));
    out.writeBytes(littleEndian(body.size()));
    out.writeBytes(body.toByteArray());
    return out.toByteArray();
  }

  private static byte[] littleEndian(int value) {
    return new byte[] {(byte) value, (byte) (value >> 8), (byte) (value >> 16), (byte) (value >> 24)};
  }

  /** 下位のビットから詰めるビット列（VP8L の並び）。 */
  private static final class BitWriter {
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private long buffer;
    private int count;

    void put(int value, int bits) {
      buffer |= (long) value << count;
      count += bits;
      while (count >= 8) {
        out.write((int) (buffer & 0xFF));
        buffer >>>= 8;
        count -= 8;
      }
    }

    byte[] bytes() {
      if (count > 0) {
        out.write((int) (buffer & 0xFF));
      }
      // 読む側が先読みしても足りるよう、0 を足しておく。
      out.writeBytes(new byte[8]);
      return out.toByteArray();
    }
  }
}
