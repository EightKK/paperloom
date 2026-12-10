package dev.paperloom.print.ipp;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * IPP の属性の値の1つ。型ごとに、整数・真偽値・文字列・コレクション・そのままのバイト列のどれかで持つ。
 *
 * <p>このライブラリが読まない型（日時・解像度・範囲など）と帯域外の値（unsupported・unknown・no-value）は、
 * 捨てずにバイト列（{@link Raw}）で持つ。知らない型が来ても、応答の残りを読めるようにするため。
 */
public sealed interface IppValue {

  /** 値の型のタグ（{@link IppTag}）。 */
  int tag();

  /** integer。 */
  static IppValue integer(int value) {
    return new Int(IppTag.INTEGER, value);
  }

  /** enum。 */
  static IppValue enumValue(int value) {
    return new Int(IppTag.ENUM, value);
  }

  /** boolean。 */
  static IppValue bool(boolean value) {
    return new Bool(value);
  }

  /** keyword。 */
  static IppValue keyword(String value) {
    return new Text(IppTag.KEYWORD, value);
  }

  /** nameWithoutLanguage。 */
  static IppValue name(String value) {
    return new Text(IppTag.NAME_WITHOUT_LANGUAGE, value);
  }

  /** uri。 */
  static IppValue uri(String value) {
    return new Text(IppTag.URI, value);
  }

  /** charset。 */
  static IppValue charset(String value) {
    return new Text(IppTag.CHARSET, value);
  }

  /** naturalLanguage。 */
  static IppValue naturalLanguage(String value) {
    return new Text(IppTag.NATURAL_LANGUAGE, value);
  }

  /** mimeMediaType。 */
  static IppValue mimeMediaType(String value) {
    return new Text(IppTag.MIME_MEDIA_TYPE, value);
  }

  /** collection。 */
  static IppValue collection(IppAttribute... members) {
    return new Collection(List.of(members));
  }

  /** integer か enum。 */
  record Int(int tag, int value) implements IppValue {

    public Int {
      if (tag != IppTag.INTEGER && tag != IppTag.ENUM) {
        throw new IllegalArgumentException("整数の値のタグではありません：" + tag);
      }
    }
  }

  /** boolean。 */
  record Bool(boolean value) implements IppValue {

    @Override
    public int tag() {
      return IppTag.BOOLEAN;
    }
  }

  /** 文字列の値。言語の付いた text・name は、読むときに言語を落として文字列だけを持つ。 */
  record Text(int tag, String value) implements IppValue {

    public Text {
      if (!IppTag.isPlainText(tag) && !IppTag.isWithLanguage(tag)) {
        throw new IllegalArgumentException("文字列の値のタグではありません：" + tag);
      }
      Objects.requireNonNull(value);
    }
  }

  /** collection。メンバーは順に並んだ属性。 */
  record Collection(List<IppAttribute> members) implements IppValue {

    public Collection {
      members = List.copyOf(members);
    }

    @Override
    public int tag() {
      return IppTag.BEG_COLLECTION;
    }
  }

  /** このライブラリが中身を読まない値。符号化されたままのバイト列で持つ。 */
  record Raw(int tag, byte[] bytes) implements IppValue {

    public Raw {
      if (IppTag.isDelimiter(tag) || IppTag.isCollectionStructure(tag) || tag > 0xFF) {
        throw new IllegalArgumentException("値のタグではありません：" + tag);
      }
      bytes = bytes.clone();
    }

    @Override
    public byte[] bytes() {
      return bytes.clone();
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof Raw raw && raw.tag == tag && Arrays.equals(raw.bytes, bytes);
    }

    @Override
    public int hashCode() {
      return 31 * tag + Arrays.hashCode(bytes);
    }

    @Override
    public String toString() {
      return "Raw[tag=" + tag + ", bytes=" + Arrays.toString(bytes) + "]";
    }
  }
}
