package dev.paperloom.pdf.barcode;

import java.util.Arrays;

/**
 * 1次元バーコードのモジュールを、バーとスペースの幅の並びから組み立てる。
 */
final class BarBuilder {

  private boolean[] bars = new boolean[64];
  private int length;

  /**
   * バーから始まる幅の並びを足す（"2112" ならバー2・スペース1・バー1・スペース2）。
   */
  BarBuilder widths(String pattern) {
    boolean bar = true;
    for (int index = 0; index < pattern.length(); index++) {
      append(bar, pattern.charAt(index) - '0');
      bar = !bar;
    }
    return this;
  }

  /** "1"（バー）と "0"（スペース）の並びを足す。 */
  BarBuilder modules(String pattern) {
    for (int index = 0; index < pattern.length(); index++) {
      append(pattern.charAt(index) == '1', 1);
    }
    return this;
  }

  BarBuilder space(int width) {
    append(false, width);
    return this;
  }

  Barcode build() {
    return Barcode.linear(Arrays.copyOf(bars, length));
  }

  private void append(boolean bar, int width) {
    if (length + width > bars.length) {
      bars = Arrays.copyOf(bars, Math.max(bars.length * 2, length + width));
    }
    Arrays.fill(bars, length, length + width, bar);
    length += width;
  }
}
