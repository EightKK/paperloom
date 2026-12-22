package dev.paperloom.pdf.generated;

// npm run generate-types が、帳票定義「名前の重なり」（form 第1版）の inputs から作った型。手で直さない。

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「名前の重なり」の印字データ（1件）。toFormData() で Paperloom に渡す形にする。
 *
 * @param values 1枚に1つずつある項目
 * @param values_ values（null は行なし）
 * @param toFormData_ toFormData（null は行なし）
 * @param item item（null は行なし）
 * @param Item Item（null は行なし）
 * @param valueMap valueMap（null は行なし）
 */
public record FormData(Values values, List<ValuesRow> values_, List<ToFormDataRow> toFormData_, List<ItemRow> item, List<ItemRow_> Item, List<ValueMapRow> valueMap) {

  /**
   * 1枚に1つずつある項目。
   *
   * @param toString_ toString
   * @param hashCode_ hashCode
   * @param class_ class
   * @param class__ class_
   * @param valueMap valueMap
   * @param wait_ wait・YYYY-MM-DD
   */
  public record Values(String toString_, Number hashCode_, String class_, String class__, String valueMap, LocalDate wait_) {}

  /**
   * valuesの1行。
   *
   * @param getClass_ getClass
   */
  public record ValuesRow(String getClass_) {}

  /**
   * toFormDataの1行。
   *
   * @param x x
   */
  public record ToFormDataRow(String x) {}

  /**
   * itemの1行。
   *
   * @param a a
   */
  public record ItemRow(String a) {}

  /**
   * Itemの1行。
   *
   * @param b b
   */
  public record ItemRow_(Number b) {}

  /**
   * valueMapの1行。
   *
   * @param c c
   */
  public record ValueMapRow(String c) {}

  /** Paperloom の描画・検証に渡す形にする。null の項目は入れず、日付は YYYY-MM-DD、日時と時刻は秒までの文字列にする。 */
  public dev.paperloom.pdf.definition.FormData toFormData() {
    Map<String, Object> valueMap = new LinkedHashMap<>();
    put(valueMap, "toString", values.toString_());
    put(valueMap, "hashCode", values.hashCode_());
    put(valueMap, "class", values.class_());
    put(valueMap, "class_", values.class__());
    put(valueMap, "valueMap", values.valueMap());
    put(valueMap, "wait", values.wait_());
    Map<String, List<Map<String, Object>>> listMap = new LinkedHashMap<>();
    listMap.put("values", this.values_ == null ? java.util.List.of() : this.values_.stream().map(row -> valuesRowMap(row)).toList());
    listMap.put("toFormData", this.toFormData_ == null ? java.util.List.of() : this.toFormData_.stream().map(row -> toFormDataRowMap(row)).toList());
    listMap.put("item", this.item == null ? java.util.List.of() : this.item.stream().map(row -> itemRowMap(row)).toList());
    listMap.put("Item", this.Item == null ? java.util.List.of() : this.Item.stream().map(row -> ItemRowMap(row)).toList());
    listMap.put("valueMap", this.valueMap == null ? java.util.List.of() : this.valueMap.stream().map(row -> valueMapRowMap(row)).toList());
    return new dev.paperloom.pdf.definition.FormData(valueMap, listMap);
  }

  private static Map<String, Object> valuesRowMap(ValuesRow row) {
    Map<String, Object> map = new LinkedHashMap<>();
    put(map, "getClass", row.getClass_());
    return map;
  }

  private static Map<String, Object> toFormDataRowMap(ToFormDataRow row) {
    Map<String, Object> map = new LinkedHashMap<>();
    put(map, "x", row.x());
    return map;
  }

  private static Map<String, Object> itemRowMap(ItemRow row) {
    Map<String, Object> map = new LinkedHashMap<>();
    put(map, "a", row.a());
    return map;
  }

  private static Map<String, Object> ItemRowMap(ItemRow_ row) {
    Map<String, Object> map = new LinkedHashMap<>();
    put(map, "b", row.b());
    return map;
  }

  private static Map<String, Object> valueMapRowMap(ValueMapRow row) {
    Map<String, Object> map = new LinkedHashMap<>();
    put(map, "c", row.c());
    return map;
  }

  private static void put(Map<String, Object> map, String key, Object value) {
    if (value instanceof LocalDate date) {
      map.put(key, date.toString());
    } else if (value instanceof LocalDateTime dateTime) {
      map.put(key, dateTime.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString());
    } else if (value instanceof LocalTime time) {
      map.put(key, time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString());
    } else if (value != null) {
      map.put(key, value);
    }
  }
}
