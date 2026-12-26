package dev.paperloom.pdf.validation;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.definition.PartTree;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.record.RecordContent;
import dev.paperloom.pdf.validation.record.RecordRules;
import dev.paperloom.pdf.validation.rules.BoundsRule;
import dev.paperloom.pdf.validation.rules.ComponentVisit;
import dev.paperloom.pdf.validation.rules.ConditionRule;
import dev.paperloom.pdf.validation.rules.DuplicateIdRule;
import dev.paperloom.pdf.validation.rules.FlexHeightRule;
import dev.paperloom.pdf.validation.rules.FormatRule;
import dev.paperloom.pdf.validation.rules.InputsRule;
import dev.paperloom.pdf.validation.rules.LabelSheetRule;
import dev.paperloom.pdf.validation.rules.NestingDepth;
import dev.paperloom.pdf.validation.rules.PaginationRule;
import dev.paperloom.pdf.validation.rules.PaperRule;
import dev.paperloom.pdf.validation.rules.PlacementRule;
import dev.paperloom.pdf.validation.rules.ReferenceRule;
import dev.paperloom.pdf.validation.rules.SheetOptionsRule;
import dev.paperloom.pdf.validation.rules.TableBreakRule;
import dev.paperloom.pdf.validation.rules.TableSpanRule;
import dev.paperloom.pdf.validation.schema.SchemaValidator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 帳票定義と印字データを、帳票定義の形式（formatVersion 1）の規則で検証する。問題は、形式で決まった
 * コード（schema.invalid・layout.out_of_bounds など）と、問題の場所（JSON Pointer）で返す。
 *
 * <pre>{@code
 * List<Issue> issues = PaperloomValidator.validateDefinition(definition);
 * if (PaperloomValidator.hasErrors(issues)) { ... }
 * }</pre>
 *
 * <p>帳票定義の意味の規則は1つずつのクラス（PaperRule・PlacementRule など。core の validation/rules と同じ分け方）、
 * 印字データの規則は {@link RecordRules} と {@link RecordContent} にある。
 */
public final class PaperloomValidator {

  private PaperloomValidator() {}

  /**
   * 帳票定義を検証する。派生定義（extends）は、基の定義と重ねた後のものを渡す（DefinitionLoader が重ねる）。
   * 形（スキーマ）に合わなければ形の問題だけを返し、合えば意味の規則も確かめる。
   */
  public static List<Issue> validateDefinition(FormDefinition definition) {
    List<Issue> issues = new ArrayList<>(definition.resolveIssues());
    issues.addAll(IssueSource.addTo(validateDefinition(definition.json()), definition));
    return issues;
  }

  public static List<Issue> validateDefinition(JsonObject definition) {
    return validateDefinitionJson(definition.asMap());
  }

  /**
   * JSON を読み込んだままの値（オブジェクトでなくてもよい）を、帳票定義として検証する。core の validateDefinition と同じ順で確かめる：
   * 入れ子の深さ（深すぎれば schema.invalid を1件だけ返す）、派生定義でないこと（reference.extends_unresolved）、
   * 形（スキーマ）、共通部品を組み込んであること（part.unresolved）、意味の規則。
   */
  public static List<Issue> validateDefinitionJson(Object definition) {
    return ComponentIds.addTo(checkDefinition(definition), definition);
  }

  private static List<Issue> checkDefinition(Object definition) {
    Issue tooDeep = NestingDepth.findTooDeep(definition);
    if (tooDeep != null) {
      return List.of(tooDeep);
    }
    if (isVariant(definition)) {
      // 派生定義は基の定義を読み込まないと検証できない。そのまま渡されたときは、使う方法を案内する（core と同じ）。
      return List.of(
          Issue.error(
              "reference.extends_unresolved",
              "/extends",
              "extends を使う派生定義です。DefinitionLoader で基の帳票定義と重ねてから検証してください"));
    }
    List<Issue> schema = SchemaValidator.of("form-definition.schema.json", "schema.invalid").validate(definition);
    if (!schema.isEmpty()) {
      return schema;
    }
    JsonObject root = JsonObject.of(definition);
    List<Issue> unresolved = unresolvedParts(root);
    if (!unresolved.isEmpty()) {
      return unresolved;
    }
    List<ComponentVisit> visits = ComponentVisit.walk(root);
    // 意味の規則。core の validate-definition.ts の DEFINITION_RULES と同じ順に並べる（問題の順も公開の振る舞い）。
    List<Issue> issues = new ArrayList<>();
    issues.addAll(PaperRule.check(root));
    issues.addAll(InputsRule.check(root));
    issues.addAll(PaginationRule.check(root, visits));
    issues.addAll(LabelSheetRule.check(root));
    issues.addAll(PlacementRule.check(visits));
    issues.addAll(BoundsRule.check(root, visits));
    issues.addAll(FlexHeightRule.check(visits));
    issues.addAll(ReferenceRule.check(root, visits));
    issues.addAll(DuplicateIdRule.check(visits));
    issues.addAll(ConditionRule.check(root, visits));
    issues.addAll(FormatRule.check(root, visits));
    issues.addAll(SheetOptionsRule.check(root));
    issues.addAll(TableBreakRule.check(root, visits));
    issues.addAll(TableSpanRule.check(visits));
    return issues;
  }

  /** 共通部品の中身はファイルを読み込まないと分からない。組み込まずに渡されたときは、使う方法を案内する（core と同じ）。 */
  private static List<Issue> unresolvedParts(JsonObject root) {
    return PartTree.walk(root.object("body"), "/body").stream()
        .filter(visit -> PartTree.isUse(visit.node()))
        .map(
            visit ->
                Issue.error(
                    "part.unresolved",
                    visit.path(),
                    "共通部品（part）を使う帳票定義です。DefinitionLoader で共通部品を組み込んでから検証してください"))
        .toList();
  }

  /**
   * 派生定義（extends を書いた定義）か。extends が null でも派生定義として扱う（core の isVariantInput と同じく、
   * 項目があるかで決める。null の extends は派生定義の形の誤りとして知らせる）。
   */
  public static boolean isVariant(Object json) {
    return json instanceof Map<?, ?> map && map.containsKey("extends");
  }

  /** 派生定義（extends を書いた定義）そのものの形を確かめる。入れ子が深すぎれば、その問題を1件だけ返す。 */
  public static List<Issue> validateVariant(JsonObject variant) {
    Issue tooDeep = NestingDepth.findTooDeep(variant.asMap());
    if (tooDeep != null) {
      return List.of(tooDeep);
    }
    return SchemaValidator.of("form-variant.schema.json", "schema.invalid").validate(variant.asMap());
  }

  /**
   * 印字データを、帳票定義の inputs に照らして検証する。場所（path）は /件の番号/values/項目 の形。
   */
  public static List<Issue> validateRecords(FormDefinition definition, List<FormData> records) {
    RecordContent content = new RecordContent(definition);
    List<Issue> issues = new ArrayList<>();
    for (int index = 0; index < records.size(); index++) {
      issues.addAll(RecordRules.check(definition, content, rawOf(records.get(index)), "/" + index));
    }
    return issues;
  }

  /**
   * JSON を読み込んだままの印字データ（配列か、1件のオブジェクト）を検証する。core の validateRecords と同じ結果になる。
   * 形の誤り（明細が配列でない、仕様にない項目があるなど）も、FormData にする前に場所付きの問題として返す。
   * 場所は、配列なら /件の番号/values/項目、1件のオブジェクトなら /values/項目 の形。
   */
  public static List<Issue> validateRecordsJson(FormDefinition definition, Object json) {
    RecordContent content = new RecordContent(definition);
    if (!(json instanceof List<?> items)) {
      return RecordRules.check(definition, content, json, "");
    }
    List<Issue> issues = new ArrayList<>();
    for (int index = 0; index < items.size(); index++) {
      issues.addAll(RecordRules.check(definition, content, items.get(index), "/" + index));
    }
    return issues;
  }

  /**
   * 印字データの形だけを確かめる（帳票定義の inputs には照らさない）。FormData を作る前に使う。
   * 場所の付け方は {@link #validateRecordsJson} と同じ。
   */
  public static List<Issue> validateRecordsShape(Object json) {
    if (!(json instanceof List<?> items)) {
      return RecordRules.shape(json, "");
    }
    List<Issue> issues = new ArrayList<>();
    for (int index = 0; index < items.size(); index++) {
      issues.addAll(RecordRules.shape(items.get(index), "/" + index));
    }
    return issues;
  }

  public static boolean hasErrors(List<Issue> issues) {
    return issues.stream().anyMatch(Issue::isError);
  }

  private static Map<String, Object> rawOf(FormData data) {
    Map<String, Object> raw = new LinkedHashMap<>();
    raw.put("values", data.values());
    raw.put("lists", data.lists());
    return raw;
  }
}
