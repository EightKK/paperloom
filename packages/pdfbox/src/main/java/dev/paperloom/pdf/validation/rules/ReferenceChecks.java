package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.values.FieldReference;
import java.util.List;

/**
 * 参照の確かめ方のうち、複数のルールで使うもの（core の validation/rules/reference-checks.ts・list-reference-checks.ts と
 * 同じ規則）。
 * 部品・条件・透かしの field（{@link #scopeReference}）と、一覧の行の項目名（{@link #rowField}）を確かめる。
 */
final class ReferenceChecks {

  private ReferenceChecks() {}

  /** 帳票の値の参照（部品・when・透かしの field）が、文法に合い、inputs にあり、その帳票で使えるか。 */
  static List<Issue> scopeReference(JsonObject definition, String reference, String path) {
    FieldReference parsed = FieldReference.parse(reference);
    if (parsed == null) {
      return List.of(Issue.error("reference.invalid_syntax", path, "参照「" + reference + "」の書き方が正しくありません"));
    }
    String mode = definition.object("pagination").string("mode");
    return switch (parsed.kind()) {
      case VALUE ->
          InputSpecs.valuesOf(definition).has(parsed.name())
              ? List.of()
              : List.of(Issue.error("reference.unknown_field", path, "項目「" + parsed.name() + "」が inputs.values にありません"));
      case PAGE_NUMBER, PAGE_COUNT, PAGE_IS_LAST ->
          "flow".equals(mode) ? List.of(pageValueUnavailable(reference, path, "single・fixedRows・labelSheet")) : List.of();
      case PAGE_SUM, PAGE_CARRIED_SUM ->
          "fixedRows".equals(mode)
              ? numberField(definition, definition.object("pagination").string("list"), parsed.field(), path)
              : List.of(pageValueUnavailable(reference, path, "fixedRows"));
      case LIST_COUNT -> listExists(definition, parsed.name(), path);
      case LIST_SUM -> numberField(definition, parsed.name(), parsed.field(), path);
      case TEXT -> textExists(definition, parsed.name(), path);
      case COPY -> copiesExist(definition, reference, path);
      // $record.number・$record.count はどの帳票でも使える。
      case RECORD_NUMBER, RECORD_COUNT -> List.of();
    };
  }

  /**
   * 一覧の行の項目名（表の列の field、行の書式・明細の行の条件の field）が、一覧の fields にあるか。
   * 一覧そのものがないときは、表の source の誤りとして別に知らせるので、ここでは何も返さない。
   */
  static List<Issue> rowField(JsonObject definition, String list, String field, String path) {
    JsonObject lists = InputSpecs.listsOf(definition);
    if (!lists.has(list)) {
      return List.of();
    }
    if (field.startsWith("$")) {
      return List.of(
          Issue.error("reference.invalid_syntax", path, "表の列の field と行の書式の条件の field には、一覧の項目名だけを指定できます"));
    }
    return lists.object(list).object("fields").has(field) ? List.of() : List.of(unknownListField(list, field, path));
  }

  /** 文言（$text.名前）が帳票定義の texts にあるか。 */
  static List<Issue> textExists(JsonObject definition, String name, String path) {
    if (definition.optionalObject("texts").map(texts -> texts.has(name)).orElse(false)) {
      return List.of();
    }
    return List.of(Issue.error("reference.unknown_text", path, "文言「" + name + "」が帳票定義の texts にありません"));
  }

  /** 一覧が inputs.lists にあるか。 */
  static List<Issue> listExists(JsonObject definition, String list, String path) {
    if (InputSpecs.listsOf(definition).has(list)) {
      return List.of();
    }
    return List.of(Issue.error("reference.unknown_list", path, "一覧「" + list + "」が inputs.lists にありません"));
  }

  private static Issue unknownListField(String list, String field, String path) {
    return Issue.error("reference.unknown_list_field", path, "項目「" + field + "」が一覧「" + list + "」の fields にありません");
  }

  /** 合計する項目が、一覧の number の項目か。 */
  private static List<Issue> numberField(JsonObject definition, String list, String field, String path) {
    if (!InputSpecs.listsOf(definition).has(list)) {
      return listExists(definition, list, path);
    }
    JsonObject fields = InputSpecs.listsOf(definition).object(list).object("fields");
    if (!fields.has(field)) {
      return List.of(unknownListField(list, field, path));
    }
    String type = fields.object(field).string("type");
    if ("number".equals(type)) {
      return List.of();
    }
    return List.of(
        Issue.error(
            "reference.not_a_number_field", path, "合計できるのは number の項目だけです。「" + list + "." + field + "」は " + type + " です"));
  }

  private static Issue pageValueUnavailable(String reference, String path, String modes) {
    return Issue.error("reference.page_value_not_available", path, "「" + reference + "」は " + modes + " の帳票でだけ使えます");
  }

  private static List<Issue> copiesExist(JsonObject definition, String reference, String path) {
    if (definition.has("copies")) {
      return List.of();
    }
    return List.of(
        Issue.error("reference.copy_value_not_available", path, "「" + reference + "」は copies（複写式の部数）を書いた帳票でだけ使えます"));
  }
}
