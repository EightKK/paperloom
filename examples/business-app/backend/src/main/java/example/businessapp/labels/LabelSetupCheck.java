package example.businessapp.labels;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.PaperloomValidator;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ラベルの設定一式を、使い始める前に確かめる。帳票定義を足したときに、出荷の当日ではなく
 * 登録した時点で誤りが分かるようにするためのもの。
 *
 * <ol>
 *   <li>帳票定義が読めて、帳票定義の形式の規則に合っている
 *   <li>帳票定義の inputs に書いた項目が、データ項目（カタログか派生項目）にあり、型が合っている
 *   <li>派生項目のテンプレートが、ある項目だけを使い、書式が正しく、循環していない
 *   <li>割り当てのマスタの行が、ある帳票（と版）を指し、同じ条件の行が期間で重なっていない
 * </ol>
 */
public final class LabelSetupCheck {

  /** 見つけた問題。error が1つでもあれば、その設定は使わない。 */
  public record Problem(boolean error, String where, String message) {

    @Override
    public String toString() {
      return (error ? "エラー " : "警告 ") + where + ": " + message;
    }
  }

  /** 書式を試すための見本の値。 */
  private static final LocalDate SAMPLE_DATE = LocalDate.of(2026, 1, 2);
  private static final Integer SAMPLE_NUMBER = 1;

  private LabelSetupCheck() {}

  public static List<Problem> check(LabelSetup setup) {
    List<Problem> problems = new ArrayList<>();
    setup.forms().loadProblems().forEach(message -> problems.add(new Problem(true, "帳票定義", message)));
    for (FormRegistry.Entry entry : setup.forms().entries()) {
      checkDefinition(entry, setup.items(), problems);
    }
    checkDerivedItems(setup.items(), problems);
    checkAssignments(setup, problems);
    return problems;
  }

  public static boolean hasErrors(List<Problem> problems) {
    return problems.stream().anyMatch(Problem::error);
  }

  private static void checkDefinition(FormRegistry.Entry entry, DataItems items, List<Problem> problems) {
    String where = entry.file().getFileName().toString();
    for (Issue issue : PaperloomValidator.validateDefinition(entry.definition())) {
      problems.add(new Problem(
          issue.severity() == Issue.Severity.ERROR, where, issue.code() + " " + issue.path() + " " + issue.message()));
    }
    JsonObject root = entry.definition().json();
    JsonObject inputs = root.has("inputs") ? root.object("inputs") : JsonObject.empty();
    if (inputs.has("values")) {
      JsonObject values = inputs.object("values");
      for (String key : values.asMap().keySet()) {
        checkType(where, "inputs.values." + key, values.object(key).string("type", "string"), items.valueType(key),
            "データ項目「" + key + "」は用意されていません", problems);
      }
    }
    if (inputs.has("lists")) {
      JsonObject lists = inputs.object("lists");
      for (String name : lists.asMap().keySet()) {
        DataItemCatalog.ListItem list = items.catalog().lists().get(name);
        if (list == null) {
          problems.add(new Problem(true, where, "inputs.lists." + name + "：一覧の項目「" + name + "」は用意されていません"));
          continue;
        }
        JsonObject fields = lists.object(name).has("fields") ? lists.object(name).object("fields") : JsonObject.empty();
        for (String field : fields.asMap().keySet()) {
          DataItemCatalog.ListField provided = list.fields().get(field);
          checkType(where, "inputs.lists." + name + ".fields." + field, fields.object(field).string("type", "string"),
              provided == null ? null : provided.type(),
              "一覧「" + name + "」に列「" + field + "」は用意されていません", problems);
        }
      }
    }
  }

  private static void checkType(
      String where, String path, String declared, DataType provided, String missingMessage, List<Problem> problems) {
    if (provided == null) {
      problems.add(new Problem(true, where, path + "：" + missingMessage));
    } else if (!provided.jsonName().equals(declared)) {
      problems.add(new Problem(true, where,
          path + "：型が違います（帳票定義は " + declared + "、データ項目は " + provided.jsonName() + "）"));
    }
  }

  private static void checkDerivedItems(DataItems items, List<Problem> problems) {
    String where = "derived-items.json";
    items.derived().loadProblems().forEach(message -> problems.add(new Problem(true, where, message)));
    for (DerivedItems.DerivedItem item : items.derived().items().values()) {
      if (items.catalog().values().containsKey(item.key())) {
        problems.add(new Problem(true, where, item.key() + "：カタログの項目と同じ名前です"));
      }
      if (item.template().isEmpty()) {
        problems.add(new Problem(true, where, item.key() + "：template がありません"));
      }
      for (DerivedItems.Part part : item.parts()) {
        if (part.key() == null) {
          continue;
        }
        DataType type = items.valueType(part.key());
        if (type == null) {
          problems.add(new Problem(true, where, item.key() + "：項目「" + part.key() + "」はありません"));
        } else if (part.pattern() != null) {
          checkPattern(where, item.key(), part, type, problems);
        }
      }
      if (inCycle(item.key(), items, new HashSet<>())) {
        problems.add(new Problem(true, where, item.key() + "：派生項目が自分自身を参照しています"));
      }
    }
  }

  private static void checkPattern(
      String where, String key, DerivedItems.Part part, DataType type, List<Problem> problems) {
    try {
      // 書式の文字として正しくても、値に当てると失敗するもの（日付に時刻の HH など）があるので、見本の値で試す。
      switch (type) {
        case DATE -> DataItems.format(SAMPLE_DATE, part.pattern());
        case NUMBER -> DataItems.format(SAMPLE_NUMBER, part.pattern());
        default -> problems.add(new Problem(true, where,
            key + "：{" + part.key() + ":" + part.pattern() + "} 文字列の項目には書式を付けられません"));
      }
    } catch (IllegalArgumentException | DateTimeException error) {
      problems.add(new Problem(true, where,
          key + "：{" + part.key() + ":" + part.pattern() + "} の書式が正しくありません（" + error.getMessage() + "）"));
    }
  }

  private static boolean inCycle(String key, DataItems items, Set<String> visiting) {
    DerivedItems.DerivedItem item = items.derived().items().get(key);
    if (item == null) {
      return false;
    }
    if (!visiting.add(key)) {
      return true;
    }
    for (DerivedItems.Part part : item.parts()) {
      if (part.key() != null && inCycle(part.key(), items, visiting)) {
        return true;
      }
    }
    visiting.remove(key);
    return false;
  }

  private static void checkAssignments(LabelSetup setup, List<Problem> problems) {
    String where = "label-assignments.json";
    setup.assignments().loadProblems().forEach(message -> problems.add(new Problem(true, where, message)));
    List<LabelAssignments.Assignment> rows = setup.assignments().rows();
    Set<String> used = new HashSet<>();
    for (LabelAssignments.Assignment row : rows) {
      String at = row.row() + "行目";
      if (row.customer() == null || row.form() == null) {
        problems.add(new Problem(true, where, at + "：customer と form は必須です"));
        continue;
      }
      setup.forms().find(row.form(), row.version()).ifPresentOrElse(
          entry -> used.add(entry.id() + "@" + entry.version()),
          () -> problems.add(new Problem(true, where, at + "：帳票「" + row.form() + "」"
              + (row.version() == null ? "" : "の第" + row.version() + "版") + "がありません")));
      if (row.validFrom() != null && row.validTo() != null && row.validTo().isBefore(row.validFrom())) {
        problems.add(new Problem(true, where, at + "：validTo が validFrom より前です"));
      }
    }
    for (int i = 0; i < rows.size(); i++) {
      for (int j = i + 1; j < rows.size(); j++) {
        LabelAssignments.Assignment a = rows.get(i);
        LabelAssignments.Assignment b = rows.get(j);
        if (a.customer() != null && b.customer() != null && a.sameConditions(b) && a.overlaps(b)) {
          problems.add(new Problem(true, where,
              a.row() + "行目と" + b.row() + "行目：条件が同じで、有効期間が重なっています"));
        }
      }
    }
    for (FormRegistry.Entry entry : setup.forms().entries()) {
      boolean latest = setup.forms().find(entry.id(), null).map(found -> found == entry).orElse(false);
      if (latest && !used.contains(entry.id() + "@" + entry.version())) {
        problems.add(new Problem(false, entry.file().getFileName().toString(),
            "割り当てのマスタのどの行からも使われていません"));
      }
    }
  }
}
