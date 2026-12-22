package dev.paperloom.pdf.validation.schema;

import java.util.List;
import java.util.Map;

/**
 * 組み合わせ（oneOf・anyOf）の判別子。部品の type やページ分けの mode のように、値で形が決まる組み合わせを見つけ、
 * その値に合う形だけで確かめられるようにする（{@link SchemaValidator} の一部）。
 */
final class SchemaDiscriminator {

  private SchemaDiscriminator() {}

  /** すべての形が同じ項目に const を持つなら、その項目の名前（部品の type、ページ分けの mode）。 */
  @SuppressWarnings("unchecked")
  static String of(List<Map<String, Object>> branches) {
    if (branches.size() < 2 || !(branches.get(0).get("properties") instanceof Map<?, ?> first)) {
      return null;
    }
    for (Object key : first.keySet()) {
      boolean everywhere =
          branches.stream().allMatch(branch -> constOf(branch, (String) key) != null);
      if (everywhere) {
        return (String) key;
      }
    }
    return null;
  }

  /** 形の項目 key の const の値。なければ null。 */
  @SuppressWarnings("unchecked")
  static Object constOf(Map<String, Object> branch, String key) {
    if (!(branch.get("properties") instanceof Map<?, ?> properties)) {
      return null;
    }
    Object property = properties.get(key);
    return property instanceof Map<?, ?> map ? ((Map<String, Object>) map).get("const") : null;
  }
}
