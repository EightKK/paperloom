package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.values.FieldReference;
import java.util.ArrayList;
import java.util.List;

/**
 * 部品が参照する項目・一覧・文言が inputs と texts にあるか、参照がその帳票で使えるかを確かめる
 * （core の validation/rules/reference-rule.ts と同じ規則・同じ順）。
 */
public final class ReferenceRule {

  private ReferenceRule() {}

  public static List<Issue> check(JsonObject definition, List<ComponentVisit> visits) {
    List<Issue> issues = new ArrayList<>();
    for (ComponentVisit visit : visits) {
      issues.addAll(component(definition, visit));
    }
    return issues;
  }

  private static List<Issue> component(JsonObject definition, ComponentVisit visit) {
    JsonObject component = visit.component();
    String path = visit.path();
    List<Issue> issues = new ArrayList<>();
    switch (visit.type()) {
      case "text", "barcode" -> {
        issues.addAll(
            ExactlyOneOf.check(
                component, List.of("text", "field"), path, visit.type() + " には text か field のどちらか1つを指定してください"));
        if (component.has("field")) {
          issues.addAll(ReferenceChecks.scopeReference(definition, component.string("field"), path + "/field"));
        }
      }
      case "image" -> issues.addAll(imageSource(definition, component, path));
      case "table", "fixedTable" -> {
        issues.addAll(columnContents(component, path));
        issues.addAll(tableColumns(definition, component, path));
        issues.addAll(columnHeaders(definition, component, path));
        issues.addAll(group(definition, component, path));
      }
      default -> {
        // 参照を持たない部品。
      }
    }
    return issues;
  }

  /** image は src か field のどちらか1つ。field は inputs.values の項目だけ（$ の参照は画像のパスにならない）。 */
  private static List<Issue> imageSource(JsonObject definition, JsonObject image, String path) {
    List<Issue> sourceIssues =
        ExactlyOneOf.check(
            image, List.of("src", "field"), path, "image には src（帳票定義の画像）か field（印字データの値で選ぶ画像）のどちらか1つを指定してください");
    if (!sourceIssues.isEmpty()) {
      return sourceIssues;
    }
    if (!image.has("field")) {
      return List.of();
    }
    String field = image.string("field");
    if (field.startsWith("$")) {
      return List.of(Issue.error("reference.invalid_syntax", path + "/field", "image の field には inputs.values の項目名だけを指定できます"));
    }
    return ReferenceChecks.scopeReference(definition, field, path + "/field");
  }

  /** 1つの列に、バーコードと画像の両方を指定していないか。どちらも省略できる（文字で描く列）ので、両方あるときだけ知らせる。 */
  private static List<Issue> columnContents(JsonObject table, String path) {
    List<Issue> issues = new ArrayList<>();
    List<JsonObject> columns = table.objects("columns");
    for (int index = 0; index < columns.size(); index++) {
      if (columns.get(index).has("barcode") && columns.get(index).has("image")) {
        issues.add(
            Issue.error(
                "schema.exactly_one_of",
                path + "/columns/" + index,
                "表の列には barcode と image を同時に指定できません。値をバーコードにする列か、値で選ぶ画像を描く列かの、どちらか1つにしてください"));
      }
    }
    return issues;
  }

  /** 表の一覧（source）があり、列の段と横に結合したセルの field がその一覧の項目であるか。 */
  private static List<Issue> tableColumns(JsonObject definition, JsonObject table, String path) {
    String source = table.string("source");
    if (!InputSpecs.listsOf(definition).has(source)) {
      return ReferenceChecks.listExists(definition, source, path + "/source");
    }
    List<Issue> issues = new ArrayList<>();
    List<ColumnCell> cells = ColumnCell.allOf(table, path);
    cells.addAll(ColumnCell.mergedOf(table, path));
    for (ColumnCell cell : cells) {
      issues.addAll(ReferenceChecks.rowField(definition, source, cell.cell().string("field"), cell.path() + "/field"));
    }
    return issues;
  }

  /** グループを分ける項目と見出しの項目が、表の一覧の行の項目か。 */
  private static List<Issue> group(JsonObject definition, JsonObject table, String path) {
    if (!table.has("group")) {
      return List.of();
    }
    JsonObject group = table.object("group");
    String source = table.string("source");
    List<Issue> issues = new ArrayList<>(ReferenceChecks.rowField(definition, source, group.string("by"), path + "/group/by"));
    String field = group.object("header").string("field");
    issues.addAll(ReferenceChecks.rowField(definition, source, field, path + "/group/header/field"));
    return issues;
  }

  /** 列の見出し（下段の見出しと、まとめの見出しも）に「$text.名前」と書いたとき、その文言が texts にあるか。 */
  private static List<Issue> columnHeaders(JsonObject definition, JsonObject table, String path) {
    List<Issue> issues = new ArrayList<>();
    List<ColumnCell> headers = ColumnCell.allOf(table, path);
    ColumnCell.headerGroupsOf(table, path).forEach(headers::addAll);
    for (ColumnCell cell : headers) {
      String name = FieldReference.textNameOf(cell.cell().string("header"));
      if (name != null) {
        issues.addAll(ReferenceChecks.textExists(definition, name, cell.path() + "/header"));
      }
    }
    return issues;
  }
}
