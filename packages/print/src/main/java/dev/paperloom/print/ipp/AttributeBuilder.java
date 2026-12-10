package dev.paperloom.print.ipp;

import java.util.ArrayList;
import java.util.List;

/**
 * 読んでいる途中の属性かコレクションのメンバー。値を1つずつ足す。値ごとに作り直すと、値の多い属性で読む時間が
 * 値の数の2乗で増えるので、書き換えられる形で持つ。
 */
final class AttributeBuilder {

  private final String name;
  private final List<IppValue> values = new ArrayList<>();

  AttributeBuilder(String name) {
    this.name = name;
  }

  void add(IppValue value) {
    values.add(value);
  }

  /** 値のない属性は符号化の規則に合わない（コレクションのメンバーの名前だけが来た場合など）。 */
  IppAttribute build() {
    if (values.isEmpty()) {
      throw IppReader.malformed("値のない属性があります：" + name);
    }
    return new IppAttribute(name, values);
  }
}
