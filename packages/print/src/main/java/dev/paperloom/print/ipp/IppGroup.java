package dev.paperloom.print.ipp;

import java.util.List;
import java.util.Optional;

/**
 * IPP の属性のグループ（操作・ジョブ・プリンタ・対応していない属性）。
 *
 * @param tag グループの区切りのタグ（{@link IppTag#OPERATION_ATTRIBUTES} など）
 * @param attributes 属性。送る順と、受け取った順のまま
 */
public record IppGroup(int tag, List<IppAttribute> attributes) {

  public IppGroup {
    if (tag < 0 || !IppTag.isDelimiter(tag) || tag == IppTag.END_OF_ATTRIBUTES) {
      throw new IllegalArgumentException("グループの区切りのタグではありません：" + tag);
    }
    attributes = List.copyOf(attributes);
  }

  /** 名前の属性。同じ名前が2つあれば最初のもの。 */
  public Optional<IppAttribute> attribute(String name) {
    return attributes.stream().filter(attribute -> attribute.name().equals(name)).findFirst();
  }

  /** 属性の名前を、並んだ順に。 */
  public List<String> names() {
    return attributes.stream().map(IppAttribute::name).toList();
  }
}
