package dev.paperloom.print.ipp;

import java.util.List;
import java.util.Optional;

/**
 * IPP の属性。名前と、1つ以上の値（1setOf の属性は複数）。
 *
 * @param name 属性の名前（{@code job-id} など）
 * @param values 値。空にはできない（IPP の符号化では、属性は必ず値を1つ以上持つ）
 */
public record IppAttribute(String name, List<IppValue> values) {

  public IppAttribute {
    if (name == null || name.isEmpty()) {
      throw new IllegalArgumentException("IPP の属性の名前が空です");
    }
    values = List.copyOf(values);
    if (values.isEmpty()) {
      throw new IllegalArgumentException("IPP の属性に値がありません：" + name);
    }
  }

  /** 値を並べた属性。 */
  public static IppAttribute of(String name, IppValue... values) {
    return new IppAttribute(name, List.of(values));
  }

  /** 最初の値が整数（integer・enum）なら、その値。 */
  public Optional<Integer> firstInteger() {
    return values.get(0) instanceof IppValue.Int value ? Optional.of(value.value()) : Optional.empty();
  }

  /** 最初の値が真偽値なら、その値。 */
  public Optional<Boolean> firstBoolean() {
    return values.get(0) instanceof IppValue.Bool value ? Optional.of(value.value()) : Optional.empty();
  }

  /** 最初の値が文字列なら、その値。 */
  public Optional<String> firstText() {
    return values.get(0) instanceof IppValue.Text value ? Optional.of(value.value()) : Optional.empty();
  }

  /** 文字列の値をすべて。文字列でない値（帯域外の値など）は飛ばす。 */
  public List<String> texts() {
    return values.stream()
        .filter(IppValue.Text.class::isInstance)
        .map(value -> ((IppValue.Text) value).value())
        .toList();
  }
}
