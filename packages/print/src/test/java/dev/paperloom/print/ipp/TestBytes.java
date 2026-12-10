package dev.paperloom.print.ipp;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * テストで、期待するバイト列を手で組み立てる。符号化の規則は持たず（それはテストの側に RFC の表のように書く）、
 * バイト・2 バイトの長さ付きの文字列を並べるだけにして、本体の IppEncoder とは別に期待値を作る。
 */
final class TestBytes {

  private final ByteArrayOutputStream out = new ByteArrayOutputStream();

  /** 空白で区切った 16 進のバイト（{@code "02 00 00 02"}）。 */
  TestBytes hex(String bytes) {
    for (String octet : bytes.trim().split("\\s+")) {
      out.write(Integer.parseInt(octet, 16));
    }
    return this;
  }

  /** 2 バイトの長さと、UTF-8 の文字列。 */
  TestBytes text(String value) {
    byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
    out.write(bytes.length >>> 8);
    out.write(bytes.length);
    out.writeBytes(bytes);
    return this;
  }

  /** そのままのバイト列。 */
  TestBytes raw(byte[] bytes) {
    out.writeBytes(bytes);
    return this;
  }

  byte[] toArray() {
    return out.toByteArray();
  }
}
