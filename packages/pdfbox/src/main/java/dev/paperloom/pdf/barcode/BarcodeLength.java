package dev.paperloom.pdf.barcode;

import java.util.Map;

/**
 * 1次元バーコードの値の長さの上限。core（bwip-js）と同じ長さで断る。上限がないと、画面では描けない値を Java だけが
 * 描き、印刷しても読み取れない幅のバーコードになる。
 */
final class BarcodeLength {

  private static final int MAX_LINEAR_LENGTH = 500;
  /**
   * GS1-128 の長さを数えるときに、AI 1つごとに足す文字数。core が使う bwip-js の数え方（AI の括弧を除き、区切りの
   * FNC1 を5文字に数える）の上限を超えないように決めている（core の barcode-input.ts と同じ）。
   */
  private static final int GS1_EXTRA_LENGTH_PER_AI = 3;
  /** 長さの上限のある種類と、理由に書く名前。ほかの1次元の種類は桁数が決まっている。 */
  private static final Map<String, String> NAMES =
      Map.of("code128", "Code 128", "code39", "Code 39", "codabar", "NW-7", "gs1-128", "GS1-128");

  private BarcodeLength() {}

  /** 長さの上限を超える値を断る。 */
  static void requireWithinLimit(String symbology, String value) {
    String name = NAMES.get(symbology);
    if (name == null) {
      return;
    }
    boolean isGs1 = "gs1-128".equals(symbology);
    long length = value.length();
    if (isGs1) {
      length += value.chars().filter(character -> character == '(').count() * GS1_EXTRA_LENGTH_PER_AI;
    }
    if (length > MAX_LINEAR_LENGTH) {
      String counting = isGs1 ? "AI 1つごとに " + GS1_EXTRA_LENGTH_PER_AI + " 文字を加えて数えて " : "";
      throw new BarcodeException(
          name + " の値が長すぎます（" + counting + length + " 文字。上限は " + MAX_LINEAR_LENGTH + " 文字）");
    }
  }
}
