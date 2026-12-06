package dev.paperloom.pdf.values;

import dev.paperloom.pdf.json.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 部品の field に書いた参照から値を取り出す。
 *
 * <table>
 *   <tr><th>書き方</th><th>意味</th></tr>
 *   <tr><td>項目名</td><td>印字データの values の項目</td></tr>
 *   <tr><td>$page.number・$page.count</td><td>ページ番号・総ページ数</td></tr>
 *   <tr><td>$page.sum.項目名</td><td>このページの行の合計（頁計）</td></tr>
 *   <tr><td>$page.carriedSum.項目名</td><td>前のページまでの行の合計（繰越）</td></tr>
 *   <tr><td>$list.一覧名.count・$list.一覧名.sum.項目名</td><td>一覧全体の行数・合計</td></tr>
 *   <tr><td>$record.number・$record.count</td><td>何件目か・全件数</td></tr>
 *   <tr><td>$text.名前</td><td>帳票定義の texts の文言</td></tr>
 *   <tr><td>$copy.label・$copy.id・$copy.number・$copy.count</td><td>複写式の部の表示名・名前・何部目か・部数</td></tr>
 * </table>
 */
public final class ValueResolver {

  private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z][A-Za-z0-9_]*$");
  private static final Pattern TEXT_LABEL = Pattern.compile("^\\$text\\.([A-Za-z][A-Za-z0-9_]*)$");

  private ValueResolver() {}

  /** 参照の値。値がない・文法に合わない参照のときは null。 */
  public static Object resolve(String reference, RenderScope scope) {
    if (!reference.startsWith("$")) {
      return IDENTIFIER.matcher(reference).matches() ? scope.values().get(reference) : null;
    }
    String[] parts = reference.substring(1).split("\\.", -1);
    return switch (parts[0]) {
      case "page" -> pageValue(parts, scope);
      case "list" -> listValue(parts, scope);
      case "record" -> recordValue(parts, scope);
      case "text" -> parts.length == 2 ? scope.texts().get(parts[1]) : null;
      case "copy" -> copyValue(parts, scope);
      default -> null;
    };
  }

  private static Object copyValue(String[] parts, RenderScope scope) {
    RenderScope.CopyScope copy = scope.copy();
    if (copy == null || parts.length != 2) {
      return null;
    }
    return switch (parts[1]) {
      case "label" -> copy.label();
      case "id" -> copy.id();
      case "number" -> copy.number();
      case "count" -> copy.count();
      default -> null;
    };
  }

  /** 表の行から項目の値を取り出す。 */
  public static Object rowValue(Map<String, Object> row, String field) {
    return row.get(field);
  }

  /** 固定の文言。「$text.名前」なら texts の文言（なければ空）にする。 */
  public static String resolveLabel(String label, Map<String, String> texts) {
    var matcher = TEXT_LABEL.matcher(label);
    return matcher.matches() ? texts.getOrDefault(matcher.group(1), "") : label;
  }

  /** 数値の項目を合計する。数値でない値は数えない。 */
  public static double sumOf(List<Map<String, Object>> rows, String field) {
    double total = 0;
    for (Map<String, Object> row : rows) {
      if (ScalarValues.isFiniteNumber(row.get(field))) {
        total += ((Number) row.get(field)).doubleValue();
      }
    }
    return total;
  }

  private static Object pageValue(String[] parts, RenderScope scope) {
    RenderScope.PageScope page = scope.page();
    if (page == null) {
      return null;
    }
    if (parts.length == 2) {
      return switch (parts[1]) {
        case "number" -> page.number();
        case "count" -> page.count();
        case "isLast" -> page.number() == page.count();
        default -> null;
      };
    }
    if (parts.length != 3) {
      return null;
    }
    return switch (parts[1]) {
      case "sum" -> sumOf(detailRows(page.rows(), page.list(), scope), parts[2]);
      case "carriedSum" -> sumOf(detailRows(rowsBefore(page, scope), page.list(), scope), parts[2]);
      default -> null;
    };
  }

  /**
   * 合計と件数に数える行。一覧に明細の行の条件（detailWhen）があれば、満たす行だけにする。
   * 変換の側で一覧に入れた小計・見出しの行を、頁計・繰越・合計に二重に数えないため。
   */
  private static List<Map<String, Object>> detailRows(
      List<Map<String, Object>> rows, String list, RenderScope scope) {
    JsonObject condition = list == null ? null : scope.detailConditions().get(list);
    if (condition == null) {
      return rows;
    }
    return rows.stream().filter(row -> Conditions.evaluateRow(condition, row)).toList();
  }

  private static Object listValue(String[] parts, RenderScope scope) {
    if (parts.length < 3) {
      return null;
    }
    List<Map<String, Object>> rows = detailRows(scope.lists().getOrDefault(parts[1], List.of()), parts[1], scope);
    if (parts.length == 3 && "count".equals(parts[2])) {
      return rows.size();
    }
    if (parts.length == 4 && "sum".equals(parts[2])) {
      return sumOf(rows, parts[3]);
    }
    return null;
  }

  private static Object recordValue(String[] parts, RenderScope scope) {
    if (parts.length != 2) {
      return null;
    }
    return switch (parts[1]) {
      case "number" -> scope.record().number();
      case "count" -> scope.record().count();
      default -> null;
    };
  }

  private static List<Map<String, Object>> rowsBefore(RenderScope.PageScope page, RenderScope scope) {
    if (page.list() == null) {
      return List.of();
    }
    List<Map<String, Object>> rows = scope.lists().getOrDefault(page.list(), List.of());
    return rows.subList(0, Math.min(page.firstRowIndex(), rows.size()));
  }
}
