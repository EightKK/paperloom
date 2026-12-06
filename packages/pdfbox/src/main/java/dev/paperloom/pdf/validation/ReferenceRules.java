package dev.paperloom.pdf.validation;

import dev.paperloom.pdf.json.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 値の参照・表示の条件・書式と、用紙全体の設定（下地・透かし・部数）を確かめる
 * （帳票定義の形式の規則のうち、参照・条件・書式・用紙の設定にかかわるもの）。
 */
final class ReferenceRules {

  private static final List<String> OPERATORS =
      List.of("equals", "notEquals", "in", "notIn", "isEmpty", "greaterThan", "greaterOrEqual", "lessThan", "lessOrEqual");
  private static final List<String> GROUPS = List.of("all", "any", "not");
  private static final Pattern TEXT_LABEL = Pattern.compile("^\\$text\\.([A-Za-z][A-Za-z0-9_]*)$");

  private final JsonObject definition;
  private final List<Issue> issues = new ArrayList<>();

  private ReferenceRules(JsonObject definition) {
    this.definition = definition;
  }

  static List<Issue> check(JsonObject definition, List<ComponentVisit> visits) {
    ReferenceRules rules = new ReferenceRules(definition);
    for (ComponentVisit visit : visits) {
      rules.component(visit);
    }
    rules.duplicateIds(visits);
    BiConsumer<String, String> scopeField = rules::scopeReference;
    for (ComponentVisit visit : visits) {
      if (visit.component().has("when")) {
        rules.condition(visit.component().object("when"), visit.path() + "/when", scopeField);
      }
    }
    if (definition.has("watermark") && definition.object("watermark").has("when")) {
      rules.condition(definition.object("watermark").object("when"), "/watermark/when", scopeField);
    }
    for (ComponentVisit visit : visits) {
      rules.rowStyles(visit);
    }
    rules.detailConditions();
    for (ComponentVisit visit : visits) {
      rules.formats(visit);
    }
    rules.sheetOptions();
    return rules.issues;
  }

  // ---- 値の参照 ----

  private void component(ComponentVisit visit) {
    JsonObject component = visit.component();
    String path = visit.path();
    switch (visit.type()) {
      case "text", "barcode" -> {
        int sources = (component.has("text") ? 1 : 0) + (component.has("field") ? 1 : 0);
        if (sources != 1) {
          issues.add(Issue.error("schema.exactly_one_of", path, visit.type() + " には text か field のどちらか1つを指定してください"));
        }
        if (component.has("field")) {
          scopeReference(component.string("field"), path + "/field");
        }
      }
      case "image" -> imageSource(component, path);
      case "table", "fixedTable" -> {
        tableColumns(component, path);
        for (ColumnCell part : columnCells(component, path)) {
          Matcher matcher = TEXT_LABEL.matcher(part.cell().string("header"));
          if (matcher.matches()) {
            textExists(matcher.group(1), part.path() + "/header");
          }
        }
      }
      default -> {
        // 参照を持たない部品。
      }
    }
  }

  /** image は src か field のどちらか1つ。field は inputs.values の項目だけ（$ の参照は画像のパスにならない）。 */
  private void imageSource(JsonObject image, String path) {
    if (image.has("src") == image.has("field")) {
      issues.add(
          Issue.error(
              "schema.exactly_one_of", path, "image には src（帳票定義の画像）か field（印字データの値で選ぶ画像）のどちらか1つを指定してください"));
      return;
    }
    if (!image.has("field")) {
      return;
    }
    String field = image.string("field");
    if (field.startsWith("$")) {
      issues.add(Issue.error("reference.invalid_syntax", path + "/field", "image の field には inputs.values の項目名だけを指定できます"));
      return;
    }
    scopeReference(field, path + "/field");
  }

  private void scopeReference(String reference, String path) {
    FieldReference parsed = FieldReference.parse(reference);
    if (parsed == null) {
      issues.add(Issue.error("reference.invalid_syntax", path, "参照「" + reference + "」の書き方が正しくありません"));
      return;
    }
    String mode = definition.object("pagination").string("mode");
    switch (parsed.kind()) {
      case VALUE -> {
        if (!values().has(parsed.name())) {
          issues.add(Issue.error("reference.unknown_field", path, "項目「" + parsed.name() + "」が inputs.values にありません"));
        }
      }
      case PAGE_NUMBER, PAGE_COUNT, PAGE_IS_LAST -> {
        if ("flow".equals(mode)) {
          issues.add(pageValueUnavailable(reference, path, "single・fixedRows・labelSheet"));
        }
      }
      case PAGE_SUM, PAGE_CARRIED_SUM -> {
        if (!"fixedRows".equals(mode)) {
          issues.add(pageValueUnavailable(reference, path, "fixedRows"));
        } else {
          numberField(definition.object("pagination").string("list"), parsed.field(), path);
        }
      }
      case LIST_COUNT -> listExists(parsed.name(), path);
      case LIST_SUM -> numberField(parsed.name(), parsed.field(), path);
      case TEXT -> textExists(parsed.name(), path);
      case COPY -> {
        if (!definition.has("copies")) {
          issues.add(
              Issue.error(
                  "reference.copy_value_not_available", path, "「" + reference + "」は copies（複写式の部数）を書いた帳票でだけ使えます"));
        }
      }
      default -> {
        // $record.number・$record.count はどの帳票でも使える。
      }
    }
  }

  private static Issue pageValueUnavailable(String reference, String path, String modes) {
    return Issue.error("reference.page_value_not_available", path, "「" + reference + "」は " + modes + " の帳票でだけ使えます");
  }

  private void textExists(String name, String path) {
    if (!definition.optionalObject("texts").map(texts -> texts.has(name)).orElse(false)) {
      issues.add(Issue.error("reference.unknown_text", path, "文言「" + name + "」が帳票定義の texts にありません"));
    }
  }

  private boolean listExists(String list, String path) {
    if (lists().has(list)) {
      return true;
    }
    issues.add(Issue.error("reference.unknown_list", path, "一覧「" + list + "」が inputs.lists にありません"));
    return false;
  }

  private void numberField(String list, String field, String path) {
    if (!listExists(list, path)) {
      return;
    }
    JsonObject fields = lists().object(list).object("fields");
    if (!fields.has(field)) {
      issues.add(unknownListField(list, field, path));
      return;
    }
    String type = fields.object(field).string("type");
    if (!"number".equals(type)) {
      issues.add(
          Issue.error(
              "reference.not_a_number_field", path, "合計できるのは number の項目だけです。「" + list + "." + field + "」は " + type + " です"));
    }
  }

  private void tableColumns(JsonObject table, String path) {
    String source = table.string("source");
    if (!listExists(source, path + "/source")) {
      return;
    }
    for (ColumnCell part : columnCells(table, path)) {
      rowField(source, part.cell().string("field"), part.path() + "/field");
    }
  }

  /**
   * 表の列の段（上段＝列そのもの、下段＝lower）と、その場所。
   *
   * @param cell 段の項目（header・field・format など）
   * @param path 段の場所（例：/body/children/1/columns/0/lower）
   */
  private record ColumnCell(JsonObject cell, String path) {}

  /** 表のすべての列の段を、列の順に、列の中は上段・下段の順に並べる（core の tableCellsOf と同じ順）。 */
  private static List<ColumnCell> columnCells(JsonObject table, String path) {
    List<ColumnCell> parts = new ArrayList<>();
    List<JsonObject> columns = table.objects("columns");
    for (int index = 0; index < columns.size(); index++) {
      JsonObject column = columns.get(index);
      String columnPath = path + "/columns/" + index;
      parts.add(new ColumnCell(column, columnPath));
      if (column.has("lower")) {
        parts.add(new ColumnCell(column.object("lower"), columnPath + "/lower"));
      }
    }
    return parts;
  }

  /**
   * 一覧の行の項目名（表の列の field、行の書式の条件の field）が、一覧の fields にあるか。
   * 一覧そのものがないときは、表の source の誤りとして別に知らせるので、ここでは何もしない。
   */
  private void rowField(String list, String field, String path) {
    if (!lists().has(list)) {
      return;
    }
    if (field.startsWith("$")) {
      issues.add(
          Issue.error("reference.invalid_syntax", path, "表の列の field と行の書式の条件の field には、一覧の項目名だけを指定できます"));
    } else if (!lists().object(list).object("fields").has(field)) {
      issues.add(unknownListField(list, field, path));
    }
  }

  private static Issue unknownListField(String list, String field, String path) {
    return Issue.error("reference.unknown_list_field", path, "項目「" + field + "」が一覧「" + list + "」の fields にありません");
  }

  private void duplicateIds(List<ComponentVisit> visits) {
    Set<String> seen = new HashSet<>();
    for (ComponentVisit visit : visits) {
      String id = visit.component().string("id", null);
      if (id != null && !seen.add(id)) {
        issues.add(Issue.error("reference.duplicate_id", visit.path() + "/id", "id「" + id + "」が重複しています"));
      }
    }
  }

  // ---- 表示の条件 ----

  /** 表の行の書式（rowStyles）の条件。field は表の一覧の行の項目名。 */
  private void rowStyles(ComponentVisit visit) {
    JsonObject table = visit.component();
    if (!table.has("rowStyles")) {
      return;
    }
    String source = table.string("source");
    BiConsumer<String, String> rowField = (field, path) -> rowField(source, field, path);
    List<JsonObject> styles = table.objects("rowStyles");
    for (int index = 0; index < styles.size(); index++) {
      condition(styles.get(index).object("when"), visit.path() + "/rowStyles/" + index + "/when", rowField);
    }
  }

  /** 一覧の明細の行の条件（inputs.lists の detailWhen）。field はその一覧の行の項目名。 */
  private void detailConditions() {
    JsonObject lists = lists();
    for (String name : lists.asMap().keySet()) {
      JsonObject list = lists.object(name);
      if (list.has("detailWhen")) {
        BiConsumer<String, String> rowField = (field, path) -> rowField(name, field, path);
        condition(list.object("detailWhen"), "/inputs/lists/" + name + "/detailWhen", rowField);
      }
    }
  }

  /**
   * 条件の形と参照を確かめる。
   *
   * @param checkField field の参照を確かめる処理（部品の when と、表の行の書式とで読み方が違う）
   */
  private void condition(JsonObject condition, String path, BiConsumer<String, String> checkField) {
    // 書いてある項目を数える。equals・notEquals は null も書ける（空と等しい）ので、値が null の項目も数える
    // （core の condition-rule.ts の !== undefined と同じ。has は null を「ない」とみなす）。
    Map<String, Object> written = condition.asMap();
    List<String> groups = GROUPS.stream().filter(written::containsKey).toList();
    long operators = OPERATORS.stream().filter(written::containsKey).count();
    if (groups.isEmpty()) {
      if (!written.containsKey("field") || operators != 1) {
        issues.add(
            Issue.error(
                "schema.exactly_one_of",
                path,
                "when には field と、比べ方（" + String.join("・", OPERATORS) + "）のどれか1つを書いてください"));
        return;
      }
      checkField.accept(condition.string("field"), path + "/field");
      return;
    }
    if (groups.size() > 1 || operators > 0 || written.containsKey("field")) {
      issues.add(Issue.error("schema.exactly_one_of", path, "all・any・not は1つだけを書き、field や比べ方と一緒には書けません"));
      return;
    }
    if (condition.has("not")) {
      condition(condition.object("not"), path + "/not", checkField);
      return;
    }
    String group = groups.get(0);
    List<JsonObject> children = condition.objects(group);
    for (int index = 0; index < children.size(); index++) {
      condition(children.get(index), path + "/" + group + "/" + index, checkField);
    }
  }

  // ---- 書式 ----

  private void formats(ComponentVisit visit) {
    JsonObject component = visit.component();
    String path = visit.path();
    switch (visit.type()) {
      case "text" -> {
        if (component.has("field") && component.has("format")) {
          format(component.raw("format"), referenceType(component.string("field")), path + "/format");
        }
      }
      case "table", "fixedTable" -> {
        JsonObject fields =
            lists().has(component.string("source")) ? lists().object(component.string("source")).object("fields") : JsonObject.empty();
        for (ColumnCell part : columnCells(component, path)) {
          JsonObject cell = part.cell();
          if (cell.has("format")) {
            String type = fields.has(cell.string("field")) ? fields.object(cell.string("field")).string("type") : null;
            format(cell.raw("format"), type, part.path() + "/format");
          }
        }
      }
      default -> {
        // 書式を持たない部品。
      }
    }
  }

  /** 参照が指す値の型。集計は数値、$text は文字。分からなければ null。 */
  private String referenceType(String field) {
    FieldReference reference = FieldReference.parse(field);
    if (reference == null) {
      return null;
    }
    return switch (reference.kind()) {
      case VALUE -> values().has(reference.name()) ? values().object(reference.name()).string("type") : null;
      case TEXT -> "string";
      case COPY -> "label".equals(reference.name()) || "id".equals(reference.name()) ? "string" : "number";
      // 真偽値。数値・日付の書式は当たらず、型の決まった項目でもないので比べない。
      case PAGE_IS_LAST -> null;
      default -> "number";
    };
  }

  @SuppressWarnings("unchecked")
  private void format(Object spec, String valueType, String path) {
    Map<String, Object> format;
    if (spec instanceof String name) {
      JsonObject formats = definition.optionalObject("formats").orElse(JsonObject.empty());
      if (!formats.has(name)) {
        issues.add(Issue.error("reference.unknown_format", path, "書式「" + name + "」が帳票定義の formats にありません"));
        return;
      }
      format = formats.object(name).asMap();
    } else {
      format = (Map<String, Object>) spec;
    }
    String type = String.valueOf(format.get("type"));
    String expected = "date".equals(type) ? "date" : "number".equals(type) ? "number" : null;
    if (expected == null || valueType == null || expected.equals(valueType)) {
      return;
    }
    issues.add(
        Issue.warning(
            "reference.format_type_mismatch", path, type + " の書式を " + valueType + " の値に使っています。値がそのまま表示されることがあります"));
  }

  // ---- 下地・透かし・部数 ----

  private void sheetOptions() {
    if ("flow".equals(definition.object("pagination").string("mode"))) {
      for (String name : List.of("background", "watermark")) {
        if (definition.has(name)) {
          issues.add(
              Issue.error(
                  "layout.flow_not_supported", "/" + name, name + " は flow の帳票では使えません。改ページの位置が決まらず、ページごとに描けないためです"));
        }
      }
    }
    if (definition.has("background") && definition.object("paper").number("marginMm") != 0) {
      issues.add(
          Issue.error(
              "layout.background_margin",
              "/paper/marginMm",
              "下地（background）を使う帳票では marginMm を 0 にしてください。下地は余白を含む用紙全体に敷くので、部品の位置も用紙の左上から測ります"));
    }
    if (definition.has("watermark")) {
      JsonObject watermark = definition.object("watermark");
      int sources = (watermark.has("text") ? 1 : 0) + (watermark.has("field") ? 1 : 0);
      if (sources != 1) {
        issues.add(Issue.error("schema.exactly_one_of", "/watermark", "watermark には text か field のどちらか1つを指定してください"));
      } else if (watermark.has("field")) {
        scopeReference(watermark.string("field"), "/watermark/field");
      }
    }
    Set<String> seen = new HashSet<>();
    List<JsonObject> copies = definition.has("copies") ? definition.objects("copies") : List.of();
    for (int index = 0; index < copies.size(); index++) {
      String id = copies.get(index).string("id");
      if (!seen.add(id)) {
        issues.add(Issue.error("reference.duplicate_id", "/copies/" + index + "/id", "部の id「" + id + "」が重複しています"));
      }
    }
  }

  private JsonObject values() {
    return definition.object("inputs").optionalObject("values").orElse(JsonObject.empty());
  }

  private JsonObject lists() {
    return definition.object("inputs").optionalObject("lists").orElse(JsonObject.empty());
  }
}
