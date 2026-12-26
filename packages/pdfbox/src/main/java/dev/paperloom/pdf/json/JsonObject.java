package dev.paperloom.pdf.json;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * JSON のオブジェクトを読むための薄い包み。
 * 必須の項目がない・型が違うときは IllegalArgumentException にする。
 */
public final class JsonObject {

  private static final JsonObject EMPTY = new JsonObject(Map.of());

  private final Map<String, Object> map;

  private JsonObject(Map<String, Object> map) {
    this.map = map;
  }

  /** 読み込んだ値を JSON のオブジェクトとして扱う。オブジェクトでなければ例外にする。 */
  @SuppressWarnings("unchecked")
  public static JsonObject of(Object value) {
    if (value instanceof Map<?, ?> source) {
      return new JsonObject((Map<String, Object>) source);
    }
    throw new IllegalArgumentException("JSON のオブジェクトではありません: " + value);
  }

  public static JsonObject empty() {
    return EMPTY;
  }

  public boolean has(String key) {
    return map.containsKey(key) && map.get(key) != null;
  }

  /** 値そのもの。ないときは null。 */
  public Object raw(String key) {
    return map.get(key);
  }

  public String string(String key) {
    Object value = map.get(key);
    if (value instanceof String text) {
      return text;
    }
    throw new IllegalArgumentException("「" + key + "」は文字列ではありません: " + value);
  }

  public String string(String key, String fallback) {
    return has(key) ? string(key) : fallback;
  }

  public double number(String key) {
    Object value = map.get(key);
    if (value instanceof Number number) {
      return number.doubleValue();
    }
    throw new IllegalArgumentException("「" + key + "」は数値ではありません: " + value);
  }

  public double number(String key, double fallback) {
    return has(key) ? number(key) : fallback;
  }

  /** 数値か、ないときは null。 */
  public Double numberOrNull(String key) {
    return has(key) ? number(key) : null;
  }

  /**
   * 整数。int の範囲を超える値は、(int) で黙って丸めると別の値（4294967297 が 1）になるので例外にする。
   * 定義の検証（JSON Schema）が範囲を確かめてから読むので、ここへ来るのは呼び出し方の誤り。
   */
  public int integer(String key, int fallback) {
    if (!has(key)) {
      return fallback;
    }
    long rounded = Math.round(number(key));
    if (rounded < Integer.MIN_VALUE || rounded > Integer.MAX_VALUE) {
      throw new IllegalArgumentException("「" + key + "」は int の範囲を超えています: " + rounded);
    }
    return (int) rounded;
  }

  public boolean bool(String key, boolean fallback) {
    Object value = map.get(key);
    return value instanceof Boolean flag ? flag : fallback;
  }

  public JsonObject object(String key) {
    return of(map.get(key));
  }

  public Optional<JsonObject> optionalObject(String key) {
    return has(key) ? Optional.of(object(key)) : Optional.empty();
  }

  /** オブジェクトの配列。ないときは空のリスト。 */
  public List<JsonObject> objects(String key) {
    List<JsonObject> result = new ArrayList<>();
    for (Object item : list(key)) {
      result.add(of(item));
    }
    return result;
  }

  /** オブジェクトの配列の配列。ないときは空のリスト。 */
  public List<List<JsonObject>> objectLists(String key) {
    List<List<JsonObject>> result = new ArrayList<>();
    for (Object items : list(key)) {
      result.add(((List<?>) items).stream().map(JsonObject::of).toList());
    }
    return result;
  }

  /** 配列。ないときは空のリスト。 */
  public List<Object> list(String key) {
    Object value = map.get(key);
    if (value == null) {
      return List.of();
    }
    if (value instanceof List<?> items) {
      return Collections.unmodifiableList(items);
    }
    throw new IllegalArgumentException("「" + key + "」は配列ではありません: " + value);
  }

  /** オブジェクトを、名前と値の組として読む。ないときは空。 */
  public Map<String, Object> entries(String key) {
    return has(key) ? object(key).asMap() : Map.of();
  }

  public Map<String, Object> asMap() {
    return Collections.unmodifiableMap(map);
  }

  /** 項目を書き換えた複製を作る（派生定義を重ねるときに使う）。 */
  public JsonObject with(String key, Object value) {
    Map<String, Object> copy = new LinkedHashMap<>(map);
    if (value == null) {
      copy.remove(key);
    } else {
      copy.put(key, value);
    }
    return new JsonObject(copy);
  }

  @Override
  public String toString() {
    return map.toString();
  }
}
