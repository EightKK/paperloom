package example.businessapp.labels;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * ラベルに渡せるデータ項目の全体：カタログの項目と派生項目。項目名から型と値を引く。
 */
public final class DataItems {

  private final DataItemCatalog catalog;
  private final DerivedItems derived;

  public DataItems(DataItemCatalog catalog, DerivedItems derived) {
    this.catalog = catalog;
    this.derived = derived;
  }

  public DataItemCatalog catalog() {
    return catalog;
  }

  public DerivedItems derived() {
    return derived;
  }

  /** 値の項目の型。その名前の項目がなければ null。派生項目は文字列。 */
  public DataType valueType(String key) {
    DataItemCatalog.ValueItem item = catalog.values().get(key);
    if (item != null) {
      return item.type();
    }
    return derived.items().containsKey(key) ? DataType.STRING : null;
  }

  /** 値の項目の名前の一覧（並べ替えたもの）。 */
  public Set<String> valueKeys() {
    Set<String> keys = new TreeSet<>(catalog.values().keySet());
    keys.addAll(derived.items().keySet());
    return keys;
  }

  /**
   * 項目の値。文字列・数値・日付（LocalDate）のどれか。値がなければ null。
   *
   * @throws IllegalArgumentException 知らない項目名のとき
   */
  public Object value(String key, LabelContext context) {
    DataItemCatalog.ValueItem item = catalog.values().get(key);
    if (item != null) {
      return item.extractor().apply(context);
    }
    DerivedItems.DerivedItem derivedItem = derived.items().get(key);
    if (derivedItem == null) {
      throw new IllegalArgumentException("データ項目「" + key + "」はありません");
    }
    StringBuilder text = new StringBuilder();
    for (DerivedItems.Part part : derivedItem.parts()) {
      if (part.key() == null) {
        text.append(part.text());
        continue;
      }
      Object value = value(part.key(), context);
      if (value == null) {
        return null;
      }
      text.append(format(value, part.pattern()));
    }
    return text.toString();
  }

  /** テンプレートの中の1つの値を文字にする。 */
  static String format(Object value, String pattern) {
    if (value instanceof LocalDate date) {
      return pattern == null ? date.toString() : date.format(DateTimeFormatter.ofPattern(pattern, Locale.ROOT));
    }
    if (value instanceof Number number) {
      if (pattern != null) {
        return new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(Locale.ROOT)).format(number);
      }
      return new BigDecimal(number.toString()).stripTrailingZeros().toPlainString();
    }
    return String.valueOf(value);
  }
}
