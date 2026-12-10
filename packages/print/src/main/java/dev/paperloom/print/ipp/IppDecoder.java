package dev.paperloom.print.ipp;

import dev.paperloom.print.PrintException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * IPP の応答（と、テストでは要求）をバイト列から読む（RFC 8010 3.1）。
 *
 * <p>相手は信頼できないので、壊れた入力はすべて {@link PrintException}（{@link PrintException.Reason#INVALID_RESPONSE}）
 * にする。長さの欄は読む前に残りと比べ、コレクションの入れ子の深さには上限を設け、知らないタグの値は捨てずに
 * バイト列で持つ。
 */
public final class IppDecoder {

  /**
   * コレクションの入れ子の上限。PWG の属性は深くても 3〜4 段（media-col の中の media-size など）。悪意のある応答で
   * 再帰が深くなって StackOverflowError にならないよう、十分な余裕を持たせたうえで止める。
   */
  static final int MAX_COLLECTION_DEPTH = 32;

  /** 整数（integer・enum）の値の長さ。 */
  private static final int INTEGER_LENGTH = 4;

  /** 真偽値の値の長さ。 */
  private static final int BOOLEAN_LENGTH = 1;

  /**
   * 読んだ結果と、その長さ。
   *
   * @param message 読んだ要求か応答
   * @param length 属性の終わりまでのバイト数。要求では、この後に文書が続く
   */
  public record Decoded(IppMessage message, int length) {}

  private IppDecoder() {}

  /**
   * 応答を読む。属性の終わりの後ろにあるバイト列は読まない。
   *
   * @throws PrintException 応答が壊れている（{@link PrintException.Reason#INVALID_RESPONSE}）
   */
  public static IppMessage decode(byte[] bytes) {
    return decodePrefix(bytes).message();
  }

  /**
   * 先頭の要求か応答を読み、属性の終わりまでの長さも返す。
   *
   * @throws PrintException 壊れている（{@link PrintException.Reason#INVALID_RESPONSE}）
   */
  public static Decoded decodePrefix(byte[] bytes) {
    IppReader reader = new IppReader(bytes);
    int version = reader.readShort();
    int code = reader.readShort();
    int requestId = reader.readInt();
    List<IppGroup> groups = readGroups(reader);
    return new Decoded(new IppMessage(version, code, requestId, groups), reader.position());
  }

  private static List<IppGroup> readGroups(IppReader reader) {
    List<IppGroup> groups = new ArrayList<>();
    GroupBuilder current = null;
    int tag = reader.readByte();
    while (tag != IppTag.END_OF_ATTRIBUTES) {
      if (IppTag.isDelimiter(tag)) {
        addTo(groups, current);
        current = startGroup(tag);
      } else if (current == null) {
        throw IppReader.malformed("グループの区切りの前に属性があります");
      } else {
        readAttribute(reader, tag, current);
      }
      tag = reader.readByte();
    }
    addTo(groups, current);
    return groups;
  }

  private static GroupBuilder startGroup(int tag) {
    if (tag == 0) {
      // 0x00 は RFC 8010 で予約されていて、グループの区切りとしては使われない。
      throw IppReader.malformed("予約されたタグ 0x00 があります");
    }
    return new GroupBuilder(tag);
  }

  private static void addTo(List<IppGroup> groups, GroupBuilder builder) {
    if (builder != null) {
      groups.add(builder.build());
    }
  }

  /** 名前が空の属性は、直前の属性の2つ目からの値（RFC 8010 3.1.5）。 */
  private static void readAttribute(IppReader reader, int tag, GroupBuilder group) {
    String name = reader.readString();
    IppValue value = readValue(reader, tag, 0);
    if (name.isEmpty()) {
      group.addValue(value);
    } else {
      group.addAttribute(name, value);
    }
  }

  /** 名前の欄を読んだ後の、値の長さと値。depth は今いるコレクションの深さ（属性の直下は 0）。 */
  private static IppValue readValue(IppReader reader, int tag, int depth) {
    byte[] value = reader.readBytes(reader.readShort());
    return switch (tag) {
      case IppTag.INTEGER, IppTag.ENUM -> new IppValue.Int(tag, toInt(value));
      case IppTag.BOOLEAN -> new IppValue.Bool(toBoolean(value));
      case IppTag.BEG_COLLECTION -> readCollection(reader, depth + 1);
      case IppTag.TEXT_WITH_LANGUAGE, IppTag.NAME_WITH_LANGUAGE -> new IppValue.Text(tag, withoutLanguage(value));
      case IppTag.END_COLLECTION, IppTag.MEMBER_ATTR_NAME ->
          throw IppReader.malformed("コレクションの外にコレクションの区切りがあります");
      default -> IppTag.isPlainText(tag)
          ? new IppValue.Text(tag, new String(value, StandardCharsets.UTF_8))
          : new IppValue.Raw(tag, value);
    };
  }

  /**
   * コレクションのメンバー（RFC 8010 3.1.6）。memberAttrName でメンバーの名前が来て、その後の値（名前の欄は空）が
   * そのメンバーの値になる。endCollection で閉じる。
   */
  private static IppValue readCollection(IppReader reader, int depth) {
    if (depth > MAX_COLLECTION_DEPTH) {
      throw IppReader.malformed("コレクションの入れ子が " + MAX_COLLECTION_DEPTH + " 段を超えています");
    }
    List<AttributeBuilder> members = new ArrayList<>();
    while (true) {
      int tag = reader.readByte();
      if (IppTag.isDelimiter(tag) || reader.readShort() != 0) {
        throw IppReader.malformed("コレクションが閉じていないか、メンバーに名前の欄があります");
      }
      if (tag == IppTag.END_COLLECTION) {
        reader.readBytes(reader.readShort());
        return new IppValue.Collection(members.stream().map(AttributeBuilder::build).toList());
      }
      if (tag == IppTag.MEMBER_ATTR_NAME) {
        members.add(new AttributeBuilder(readMemberName(reader)));
      } else if (members.isEmpty()) {
        throw IppReader.malformed("コレクションのメンバーの名前の前に値があります");
      } else {
        members.getLast().add(readValue(reader, tag, depth));
      }
    }
  }

  private static String readMemberName(IppReader reader) {
    String name = reader.readString();
    if (name.isEmpty()) {
      throw IppReader.malformed("コレクションのメンバーの名前が空です");
    }
    return name;
  }

  private static int toInt(byte[] value) {
    if (value.length != INTEGER_LENGTH) {
      throw IppReader.malformed("整数の値の長さが " + value.length + " バイトです");
    }
    return new IppReader(value).readInt();
  }

  private static boolean toBoolean(byte[] value) {
    if (value.length != BOOLEAN_LENGTH || (value[0] != 0 && value[0] != 1)) {
      throw IppReader.malformed("真偽値の値が誤っています");
    }
    return value[0] == 1;
  }

  /** 言語の付いた文字列（RFC 8010 3.9）は、言語の長さ・言語・文字列の長さ・文字列の順。文字列だけを返す。 */
  private static String withoutLanguage(byte[] value) {
    IppReader reader = new IppReader(value);
    reader.readString();
    return reader.readString();
  }
}
