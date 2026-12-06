package example.businessapp.labels;

import java.util.Locale;

/** データ項目の型。帳票定義の inputs の type と同じ名前。 */
public enum DataType {
  STRING,
  NUMBER,
  DATE;

  /** 帳票定義の inputs に書く名前（string・number・date）。 */
  public String jsonName() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** 帳票定義の inputs の type から。知らない名前なら null。 */
  public static DataType ofJsonName(String name) {
    for (DataType type : values()) {
      if (type.jsonName().equals(name)) {
        return type;
      }
    }
    return null;
  }
}
