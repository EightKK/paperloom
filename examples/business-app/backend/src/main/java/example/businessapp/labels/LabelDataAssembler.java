package example.businessapp.labels;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.JsonObject;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 帳票定義の inputs を見て、その帳票が使う項目だけの印字データを作る。
 * どの得意先のラベルでも同じ処理で、得意先ごとの分岐はない。
 */
public final class LabelDataAssembler {

  private final DataItems items;

  public LabelDataAssembler(DataItems items) {
    this.items = items;
  }

  /** 箱1つ分の印字データ。値のない項目は入れない（必須の項目なら、描く前の検証で分かる）。 */
  public FormData assemble(FormDefinition definition, LabelContext context) {
    JsonObject root = definition.json();
    JsonObject inputs = root.has("inputs") ? root.object("inputs") : JsonObject.empty();
    Map<String, Object> values = new LinkedHashMap<>();
    if (inputs.has("values")) {
      for (String key : inputs.object("values").asMap().keySet()) {
        Object value = toData(items.value(key, context));
        if (value != null) {
          values.put(key, value);
        }
      }
    }
    Map<String, List<Map<String, Object>>> lists = new LinkedHashMap<>();
    if (inputs.has("lists")) {
      JsonObject declaredLists = inputs.object("lists");
      for (String name : declaredLists.asMap().keySet()) {
        DataItemCatalog.ListItem list = items.catalog().lists().get(name);
        JsonObject declared = declaredLists.object(name);
        List<String> fields = declared.has("fields") ? List.copyOf(declared.object("fields").asMap().keySet()) : List.of();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (DataItemCatalog.Row row : list.rows().apply(context)) {
          Map<String, Object> cells = new LinkedHashMap<>();
          for (String field : fields) {
            Object value = toData(list.fields().get(field).extractor().apply(row));
            if (value != null) {
              cells.put(field, value);
            }
          }
          rows.add(cells);
        }
        lists.put(name, rows);
      }
    }
    return new FormData(values, lists);
  }

  /** 印字データの形にする（日付は YYYY-MM-DD の文字列）。 */
  private static Object toData(Object value) {
    if (value instanceof LocalDate date) {
      return date.toString();
    }
    return value;
  }
}
