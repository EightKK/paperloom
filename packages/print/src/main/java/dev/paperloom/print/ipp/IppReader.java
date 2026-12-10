package dev.paperloom.print.ipp;

import dev.paperloom.print.PrintException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * 受け取ったバイト列を先頭から読む。読む前に必ず残りの長さを確かめ、足りなければ {@link PrintException} にする。
 * 応答はプリンタ（信頼できない相手）から来るので、長さの欄をそのまま信じて配列の外を読まないようにする。
 */
final class IppReader {

  private final byte[] bytes;
  private int position;

  IppReader(byte[] bytes) {
    this.bytes = bytes;
  }

  /** 壊れた応答を表す例外。 */
  static PrintException malformed(String detail) {
    return new PrintException(PrintException.Reason.INVALID_RESPONSE, "IPP の応答が壊れています（" + detail + "）");
  }

  /** 読み終えたバイト数。 */
  int position() {
    return position;
  }

  int readByte() {
    require(1);
    return bytes[position++] & 0xFF;
  }

  int readShort() {
    return readByte() << 8 | readByte();
  }

  int readInt() {
    return readShort() << 16 | readShort();
  }

  /** 長さの欄の値だけ読む。長さは 2 バイトの欄から読むので、大きくても 65535 バイトで、大きな配列は作らない。 */
  byte[] readBytes(int length) {
    require(length);
    byte[] read = Arrays.copyOfRange(bytes, position, position + length);
    position += length;
    return read;
  }

  /** 2 バイトの長さの欄と、その長さの UTF-8 の文字列。 */
  String readString() {
    return new String(readBytes(readShort()), StandardCharsets.UTF_8);
  }

  private void require(int length) {
    if (length > bytes.length - position) {
      throw malformed("途中で終わっています。" + position + " バイト目から " + length + " バイトを読めません");
    }
  }
}
