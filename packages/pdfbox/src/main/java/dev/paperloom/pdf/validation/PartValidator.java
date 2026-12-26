package dev.paperloom.pdf.validation;

import dev.paperloom.pdf.definition.PartTree;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.rules.NestingDepth;
import dev.paperloom.pdf.validation.schema.SchemaValidator;
import dev.paperloom.pdf.values.FieldReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 共通部品のファイルを、それだけで検証する（形と、中の参照。core の validation/parts/validate-part.ts と同じ）。
 * 使う帳票との組み合わせで決まることは、共通部品を組み込んだ後の帳票定義の検証が確かめる。
 */
public final class PartValidator {

  /** 使う場所に書く項目。共通部品の中身のいちばん外側には書けない。 */
  private static final List<String> KEYS_NOT_IN_BODY = List.of("id", "xMm", "yMm", "weight", "when");

  private static final Set<String> CONTAINER_TYPES = Set.of("box", "stack", "row");
  private static final String BODY_PATH = "/body";

  private PartValidator() {}

  /** JSON を読み込んだままの値が、共通部品として書かれているか（kind が part か）。 */
  public static boolean isPart(Object json) {
    return json instanceof Map<?, ?> map && "part".equals(map.get("kind"));
  }

  /** @param input JSON を読み込んだままの値 */
  public static List<Issue> validate(Object input) {
    Issue tooDeep = NestingDepth.findTooDeep(input);
    if (tooDeep != null) {
      return List.of(tooDeep);
    }
    List<Issue> schema = SchemaValidator.of("form-part.schema.json", "schema.invalid").validate(input);
    return ComponentIds.addTo(schema.isEmpty() ? check(JsonObject.of(input)) : schema, input);
  }

  private static List<Issue> check(JsonObject part) {
    List<PartTree.Visit> visits = PartTree.walk(part.object("body"), BODY_PATH);
    List<Issue> issues = new ArrayList<>(checkRoot(part.object("body")));
    for (PartTree.Visit visit : visits) {
      String type = visit.node().string("type");
      if (type.equals("table") || type.equals("fixedTable")) {
        issues.add(Issue.error("part.not_supported", visit.path(), "共通部品に表（table・fixedTable）は置けません"));
      }
    }
    visits.forEach(visit -> issues.addAll(checkReferences(visit, part)));
    issues.addAll(checkDuplicateIds(visits));
    return issues;
  }

  private static List<Issue> checkRoot(JsonObject body) {
    if (!CONTAINER_TYPES.contains(body.string("type"))) {
      return List.of(
          Issue.error("part.not_supported", BODY_PATH + "/type", "共通部品の body は box・stack・row のどれかにしてください"));
    }
    return KEYS_NOT_IN_BODY.stream()
        .filter(body::has)
        .map(
            key ->
                Issue.error(
                    "part.not_supported",
                    BODY_PATH + "/" + key,
                    "共通部品の body に " + key + " は書けません。使う場所（type が part の部品）に書いてください"))
        .toList();
  }

  private static List<Issue> checkReferences(PartTree.Visit visit, JsonObject part) {
    List<Issue> issues = new ArrayList<>();
    for (PartTree.Reference reference : PartTree.references(visit)) {
      Issue issue = checkReference(reference, part);
      if (issue != null) {
        issues.add(issue);
      }
    }
    if (visit.node().raw("format") instanceof String format && !part.entries("formats").containsKey(format)) {
      issues.add(
          Issue.error(
              "reference.unknown_format", visit.path() + "/format", "書式「" + format + "」は共通部品の formats にありません"));
    }
    return issues;
  }

  /** 参照の問題。なければ null。 */
  private static Issue checkReference(PartTree.Reference target, JsonObject part) {
    String reference = target.reference();
    FieldReference parsed = FieldReference.parse(reference);
    if (parsed == null) {
      return Issue.error("reference.invalid_syntax", target.path(), "参照「" + reference + "」の書き方が正しくありません");
    }
    return switch (parsed.kind()) {
      case VALUE ->
          part.entries("fields").containsKey(parsed.name())
              ? null
              : Issue.error(
                  "reference.unknown_field", target.path(), "項目「" + parsed.name() + "」は共通部品の fields にありません");
      case TEXT ->
          part.entries("texts").containsKey(parsed.name())
              ? null
              : Issue.error(
                  "reference.unknown_text", target.path(), "文言「" + parsed.name() + "」は共通部品の texts にありません");
      case LIST_COUNT, LIST_SUM, PAGE_SUM, PAGE_CARRIED_SUM ->
          Issue.error("part.not_supported", target.path(), "共通部品では、一覧の件数と合計（" + reference + "）を使えません");
      default -> null;
    };
  }

  private static List<Issue> checkDuplicateIds(List<PartTree.Visit> visits) {
    Set<String> seen = new HashSet<>();
    List<Issue> issues = new ArrayList<>();
    for (PartTree.Visit visit : visits) {
      if (visit.node().has("id") && !seen.add(visit.node().string("id"))) {
        issues.add(
            Issue.error(
                "reference.duplicate_id", visit.path() + "/id", "id「" + visit.node().string("id") + "」が重複しています"));
      }
    }
    return issues;
  }
}
