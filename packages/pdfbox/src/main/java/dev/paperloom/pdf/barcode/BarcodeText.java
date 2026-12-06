package dev.paperloom.pdf.barcode;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * バーコードにする値の文字。対になっていないサロゲート（UTF-16 の片割れ）は、文字化けや文字の途中での切り詰めで
 * 起きる。String.getBytes は黙って「?」に置き換えるので、元と違う値のバーコードを描いてしまう。core（bwip-js の前の
 * barcode-input.ts）と同じく、値として受け付けない。
 */
final class BarcodeText {

  /** core の barcode-input.ts と同じ理由。 */
  static final String LONE_SURROGATE_MESSAGE =
      "対になっていないサロゲート（文字の片割れ）を含んでいます。文字化けや、文字の途中での切り詰めがないか確かめてください";

  private BarcodeText() {}

  /** 対になっていないサロゲートがあれば断る。 */
  static void requireWellFormed(String value) {
    for (int index = 0; index < value.length(); index++) {
      char character = value.charAt(index);
      if (Character.isHighSurrogate(character)
          && index + 1 < value.length()
          && Character.isLowSurrogate(value.charAt(index + 1))) {
        index++;
      } else if (Character.isSurrogate(character)) {
        throw new BarcodeException(LONE_SURROGATE_MESSAGE);
      }
    }
  }

  /** 値の UTF-8 のバイト列。置き換えずに、符号にできない文字があれば断る。 */
  static byte[] utf8(String value) {
    try {
      ByteBuffer encoded =
          StandardCharsets.UTF_8
              .newEncoder()
              .onMalformedInput(CodingErrorAction.REPORT)
              .onUnmappableCharacter(CodingErrorAction.REPORT)
              .encode(CharBuffer.wrap(value));
      return Arrays.copyOfRange(encoded.array(), encoded.position(), encoded.limit());
    } catch (CharacterCodingException error) {
      throw new BarcodeException(LONE_SURROGATE_MESSAGE);
    }
  }
}
