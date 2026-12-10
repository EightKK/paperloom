package dev.paperloom.print.ipp;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * IPP の要求をバイト列にする（RFC 8010 3.1）。文書は含めない（送るときに、写しを作らずに後ろへつなぐため）。
 *
 * <pre>{@code
 * byte[] request = IppEncoder.encode(new IppMessage(IppMessage.VERSION_2_0, IppOperation.PRINT_JOB, 1, groups));
 * }</pre>
 */
public final class IppEncoder {

  /** 名前と値の長さを書く欄は 2 バイトなので、これより長いものは符号化できない。 */
  private static final int MAX_FIELD_LENGTH = 0xFFFF;

  /** 整数の値の長さ（4 バイトの符号付き整数）。 */
  private static final int INTEGER_LENGTH = 4;

  /** 真偽値の値の長さ。 */
  private static final int BOOLEAN_LENGTH = 1;

  private static final byte[] EMPTY = new byte[0];

  private IppEncoder() {}

  /**
   * 要求を符号化する。最後に属性の終わり（end-of-attributes）を付ける。
   *
   * @throws IllegalArgumentException 名前か値が 65535 バイトを超える、または言語の付いた文字列の値がある
   */
  public static byte[] encode(IppMessage message) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    writeShort(out, message.version());
    writeShort(out, message.code());
    writeInt(out, message.requestId());
    for (IppGroup group : message.groups()) {
      out.write(group.tag());
      group.attributes().forEach(attribute -> writeAttribute(out, attribute));
    }
    out.write(IppTag.END_OF_ATTRIBUTES);
    return out.toByteArray();
  }

  /** 2つ目からの値は、名前を空（長さ 0）にして同じ属性の続きとして書く（RFC 8010 3.1.5）。 */
  private static void writeAttribute(ByteArrayOutputStream out, IppAttribute attribute) {
    String name = attribute.name();
    for (IppValue value : attribute.values()) {
      writeValue(out, name, value);
      name = "";
    }
  }

  private static void writeValue(ByteArrayOutputStream out, String name, IppValue value) {
    switch (value) {
      case IppValue.Int number -> {
        writeHeader(out, number.tag(), name, INTEGER_LENGTH);
        writeInt(out, number.value());
      }
      case IppValue.Bool flag -> {
        writeHeader(out, IppTag.BOOLEAN, name, BOOLEAN_LENGTH);
        out.write(flag.value() ? 1 : 0);
      }
      case IppValue.Text text -> writeText(out, name, text);
      case IppValue.Collection collection -> writeCollection(out, name, collection);
      case IppValue.Raw raw -> writeField(out, raw.tag(), name, raw.bytes());
    }
  }

  private static void writeText(ByteArrayOutputStream out, String name, IppValue.Text text) {
    if (IppTag.isWithLanguage(text.tag())) {
      // 送る文字列は attributes-natural-language の言語として扱わせるので、言語付きの値は作らない。
      throw new IllegalArgumentException("言語の付いた文字列は送りません：" + name);
    }
    writeField(out, text.tag(), name, text.value().getBytes(StandardCharsets.UTF_8));
  }

  /**
   * コレクション（RFC 8010 3.1.6）。始まりの値は空で、メンバーごとに名前（memberAttrName）と値を続け、
   * 終わり（endCollection）で閉じる。メンバーの値は、名前の欄を空にして書く。
   */
  private static void writeCollection(ByteArrayOutputStream out, String name, IppValue.Collection collection) {
    writeField(out, IppTag.BEG_COLLECTION, name, EMPTY);
    for (IppAttribute member : collection.members()) {
      writeField(out, IppTag.MEMBER_ATTR_NAME, "", member.name().getBytes(StandardCharsets.UTF_8));
      member.values().forEach(value -> writeValue(out, "", value));
    }
    writeField(out, IppTag.END_COLLECTION, "", EMPTY);
  }

  private static void writeField(ByteArrayOutputStream out, int tag, String name, byte[] value) {
    writeHeader(out, tag, name, value.length);
    out.writeBytes(value);
  }

  /** タグ・名前の長さ・名前・値の長さ。値そのものは呼び出し側が続けて書く。 */
  private static void writeHeader(ByteArrayOutputStream out, int tag, String name, int valueLength) {
    byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
    if (nameBytes.length > MAX_FIELD_LENGTH || valueLength > MAX_FIELD_LENGTH) {
      throw new IllegalArgumentException("IPP の属性の名前か値が長すぎます：" + name);
    }
    out.write(tag);
    writeShort(out, nameBytes.length);
    out.writeBytes(nameBytes);
    writeShort(out, valueLength);
  }

  private static void writeShort(ByteArrayOutputStream out, int value) {
    out.write(value >>> 8);
    out.write(value);
  }

  private static void writeInt(ByteArrayOutputStream out, int value) {
    writeShort(out, value >>> 16);
    writeShort(out, value & 0xFFFF);
  }
}
