package dev.paperloom.pdf.definition;

import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.PaperloomValidator;
import dev.paperloom.pdf.validation.ValidationException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 1件の印字データ。values は1枚に1つずつある項目、lists は明細などの一覧。
 * 値は String・Number・Boolean・null のいずれか。
 */
public record FormData(Map<String, Object> values, Map<String, List<Map<String, Object>>> lists) {

  /** 印字データの配列（JSON）を読み込む。 */
  public static List<FormData> listFromJson(String json) {
    return listFrom(Json.parse(json));
  }

  /** 印字データの配列のファイルを読み込む。 */
  public static List<FormData> listFromFile(Path file) {
    return listFrom(Json.read(file));
  }

  /**
   * 読み込んだ JSON（配列か、1件のオブジェクト）から作る。
   *
   * @throws ValidationException 印字データの形が仕様と合わないとき（明細が配列でない、仕様にない項目があるなど）。
   *     合わない部分を黙って捨てると、明細のない帳票が問題なしとして印刷されてしまうため
   */
  public static List<FormData> listFrom(Object json) {
    List<Issue> issues = PaperloomValidator.validateRecordsShape(json);
    if (PaperloomValidator.hasErrors(issues)) {
      throw new ValidationException("印字データ", issues);
    }
    List<FormData> result = new ArrayList<>();
    if (json instanceof List<?> items) {
      for (Object item : items) {
        result.add(from(JsonObject.of(item)));
      }
    } else {
      result.add(from(JsonObject.of(json)));
    }
    return result;
  }

  /** 形を確かめた1件の印字データから作る（形は {@link PaperloomValidator#validateRecordsShape} で確かめておく）。 */
  public static FormData from(JsonObject data) {
    Map<String, List<Map<String, Object>>> lists = new LinkedHashMap<>();
    data.entries("lists").forEach((name, rows) -> lists.put(name, rowsOf(rows)));
    return new FormData(data.entries("values"), lists);
  }

  private static List<Map<String, Object>> rowsOf(Object rows) {
    List<Map<String, Object>> result = new ArrayList<>();
    if (rows instanceof List<?> items) {
      for (Object item : items) {
        result.add(JsonObject.of(item).asMap());
      }
    }
    return result;
  }
}
