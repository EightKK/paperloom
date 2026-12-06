package dev.paperloom.pdf;

import static dev.paperloom.pdf.CheckDefinitions.object;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.values.Conditions;
import dev.paperloom.pdf.values.RenderScope;
import dev.paperloom.pdf.values.ValueFormatter;
import java.util.List;
import java.util.Map;

/** {@link LibraryCheck} の確認のうち、値の書式と表示の条件。 */
final class ValueChecks {

  private ValueChecks() {}

  static void formats(CheckResults results) {
    Map<String, JsonObject> named = Map.of("date", object("{\"type\":\"date\",\"pattern\":\"yyyy/MM/dd\"}"));
    results.check("数値の3桁区切り", format(1250, "{\"format\":{\"type\":\"number\"},\"suffix\":\" 個\"}"), "1,250 個");
    results.check("小数2桁", format(1250.5, "{\"format\":{\"type\":\"number\",\"fractionDigits\":2}}"), "1,250.50");
    results.check("四捨五入", format(2.345, "{\"format\":{\"type\":\"number\",\"fractionDigits\":2}}"), "2.35");
    results.check("負の数（△）", format(-300, "{\"format\":{\"type\":\"number\",\"negative\":\"triangle\"}}"), "△300");
    results.check("0埋め", format(123, "{\"format\":{\"type\":\"number\",\"minIntegerDigits\":5,\"grouping\":false}}"), "00123");
    results.check("小数の既定（6桁まで）", format(0.1 + 0.2, "{\"format\":{\"type\":\"number\"}}"), "0.3");
    results.check("日付（日本語の曜日）",
        format("2026-12-04", "{\"format\":{\"type\":\"date\",\"pattern\":\"yyyy年M月d日（EEE）\"}}"), "2026年12月4日（金）");
    results.check("日付（英語の月名）",
        format("2026-12-04", "{\"format\":{\"type\":\"date\",\"pattern\":\"MMM d, yyyy\",\"locale\":\"en\"}}"), "Dec 4, 2026");
    results.check("日付（和暦）",
        format("2026-12-04", "{\"format\":{\"type\":\"date\",\"pattern\":\"yyyy年M月\",\"calendar\":\"japanese\"}}"), "令和8年12月");
    results.check("名前付きの書式", ValueFormatter.format("2026-12-04", object("{\"format\":\"date\"}"), named), "2026/12/04");
    results.check("桁そろえ", format("123", "{\"format\":{\"type\":\"text\",\"padStart\":{\"length\":6}}}"), "000123");
    results.check("対応表", format(1, "{\"format\":{\"type\":\"map\",\"entries\":{\"1\":\"出荷済\"}}}"), "出荷済");
    results.check("対応表にない値", format(9, "{\"format\":{\"type\":\"map\",\"entries\":{\"1\":\"出荷済\"},\"fallback\":\"-\"}}"), "-");
    results.check("空の値", format(null, "{\"prefix\":\"¥\",\"emptyText\":\"—\"}"), "—");
    results.check("整数として持つ小数", format(3.0, "{}"), "3");
  }

  static void conditions(CheckResults results) {
    RenderScope scope = scope(Map.of("coolType", "chilled", "priority", 1, "dueDate", "2026-12-10"), List.of());
    results.check("equals（数と文字）", Conditions.evaluate(object("{\"field\":\"priority\",\"equals\":\"1\"}"), scope), true);
    results.check("isEmpty: false", Conditions.evaluate(object("{\"field\":\"coolType\",\"isEmpty\":false}"), scope), true);
    results.check("ない項目は空", Conditions.evaluate(object("{\"field\":\"memo\",\"isEmpty\":true}"), scope), true);
    results.check("in", Conditions.evaluate(object("{\"field\":\"coolType\",\"in\":[\"frozen\",\"chilled\"]}"), scope), true);
    results.check("日付の大小", Conditions.evaluate(object("{\"field\":\"dueDate\",\"lessThan\":\"2026-12-31\"}"), scope), true);
    results.check("空の値は大小が成り立たない", Conditions.evaluate(object("{\"field\":\"memo\",\"lessThan\":\"z\"}"), scope), false);
    results.check("all・not",
        Conditions.evaluate(
            object("{\"all\":[{\"field\":\"priority\",\"equals\":1},{\"not\":{\"field\":\"coolType\",\"equals\":\"frozen\"}}]}"), scope),
        true);
  }

  private static String format(Object value, String options) {
    return ValueFormatter.format(value, object(options), Map.of());
  }

  private static RenderScope scope(Map<String, Object> values, List<Map<String, Object>> rows) {
    return new RenderScope(
        values,
        Map.of("lines", rows),
        Map.of("honorific", "様"),
        new RenderScope.RecordPosition(1, 1),
        new RenderScope.PageScope(1, 1, "lines", rows, 0),
        null);
  }
}
