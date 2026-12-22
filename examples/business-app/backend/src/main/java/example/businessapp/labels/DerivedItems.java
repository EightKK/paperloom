package example.businessapp.labels;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 派生項目。カタログの項目を組み合わせて作る文字列（得意先ごとのバーコードの中身、番号の書き方など）を、
 * コードではなく設定ファイル（derived-items.json）に書く。
 *
 * <pre>{@code
 * { "items": {
 *     "packageKey": { "description": "箱のバーコード", "template": "{shipmentNo}-{packageNumber:000}" } } }
 * }</pre>
 *
 * テンプレートの {項目名} は項目の値、{項目名:書式} は書式を当てた値（日付は yyyyMMdd などの日付の書式、
 * 数値は 000 や #,##0 などの数値の書式）。{{ と }} は文字の { と }。使う項目のどれかの値がなければ、
 * 派生項目の値もない（null）。
 */
public final class DerivedItems {

  /** テンプレートの1区切り。key が null なら文字そのもの。 */
  public record Part(String text, String key, String pattern) {}

  /** 派生項目。 */
  public record DerivedItem(String key, String description, String template, List<Part> parts) {}

  private final Map<String, DerivedItem> items;

  private final List<String> loadProblems;

  private DerivedItems(Map<String, DerivedItem> items, List<String> loadProblems) {
    this.items = Collections.unmodifiableMap(items);
    this.loadProblems = List.copyOf(loadProblems);
  }

  public static DerivedItems none() {
    return new DerivedItems(Map.of(), List.of());
  }

  /** 設定ファイルを読む。ファイルがなければ派生項目なし。区切れないテンプレートは loadProblems に入れる。 */
  public static DerivedItems load(Path file) {
    if (!Files.isRegularFile(file)) {
      return none();
    }
    try {
      JsonNode root = new ObjectMapper().readTree(file.toFile());
      Map<String, DerivedItem> items = new LinkedHashMap<>();
      List<String> problems = new ArrayList<>();
      for (Map.Entry<String, JsonNode> entry : root.path("items").properties()) {
        String template = entry.getValue().path("template").asText("");
        List<Part> parts = List.of();
        try {
          parts = parse(template);
        } catch (IllegalArgumentException error) {
          // 項目は残す。なくすと、この項目を使う帳票定義まで「項目がない」という問題になり、原因が分かりにくい。
          problems.add(entry.getKey() + "：" + error.getMessage());
        }
        items.put(entry.getKey(), new DerivedItem(
            entry.getKey(), entry.getValue().path("description").asText(""), template, parts));
      }
      return new DerivedItems(items, problems);
    } catch (JsonProcessingException error) {
      return new DerivedItems(Map.of(), List.of("JSON として読めません（" + error.getOriginalMessage() + "）"));
    } catch (IOException error) {
      throw new UncheckedIOException("派生項目の設定を読めません: " + file, error);
    }
  }

  public Map<String, DerivedItem> items() {
    return items;
  }

  /** 読むときに見つけた問題。1つでもあれば、この派生項目は使わない（{@link LabelSetupCheck}）。 */
  public List<String> loadProblems() {
    return loadProblems;
  }

  /** テンプレートを区切る。閉じていない { は例外にする。 */
  static List<Part> parse(String template) {
    List<Part> parts = new ArrayList<>();
    StringBuilder text = new StringBuilder();
    for (int index = 0; index < template.length(); index++) {
      char c = template.charAt(index);
      if ((c == '{' || c == '}') && index + 1 < template.length() && template.charAt(index + 1) == c) {
        text.append(c);
        index++;
      } else if (c == '{') {
        int end = template.indexOf('}', index);
        if (end < 0) {
          throw new IllegalArgumentException("テンプレートの { が閉じていません: " + template);
        }
        if (!text.isEmpty()) {
          parts.add(new Part(text.toString(), null, null));
          text.setLength(0);
        }
        String inside = template.substring(index + 1, end);
        int colon = inside.indexOf(':');
        parts.add(colon < 0
            ? new Part(null, inside.strip(), null)
            : new Part(null, inside.substring(0, colon).strip(), inside.substring(colon + 1)));
        index = end;
      } else {
        text.append(c);
      }
    }
    if (!text.isEmpty()) {
      parts.add(new Part(text.toString(), null, null));
    }
    return parts;
  }
}
