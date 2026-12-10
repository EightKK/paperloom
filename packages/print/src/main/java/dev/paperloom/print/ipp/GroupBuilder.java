package dev.paperloom.print.ipp;

import java.util.ArrayList;
import java.util.List;

/** 読んでいる途中のグループ。2つ目からの値を直前の属性に足すため、読み終えるまでは書き換えられる形で持つ。 */
final class GroupBuilder {

  private final int tag;
  private final List<AttributeBuilder> attributes = new ArrayList<>();

  GroupBuilder(int tag) {
    this.tag = tag;
  }

  void addAttribute(String name, IppValue value) {
    AttributeBuilder attribute = new AttributeBuilder(name);
    attribute.add(value);
    attributes.add(attribute);
  }

  /** 名前の空の値は、このグループの直前の属性の続き。前のグループの属性には足さない。 */
  void addValue(IppValue value) {
    if (attributes.isEmpty()) {
      throw IppReader.malformed("グループの最初の属性に名前がありません");
    }
    attributes.getLast().add(value);
  }

  IppGroup build() {
    return new IppGroup(tag, attributes.stream().map(AttributeBuilder::build).toList());
  }
}
