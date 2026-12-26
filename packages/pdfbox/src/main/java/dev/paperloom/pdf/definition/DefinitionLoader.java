package dev.paperloom.pdf.definition;

import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.PaperloomValidator;
import dev.paperloom.pdf.validation.ValidationException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 帳票定義を読み込む。派生定義（extends あり）なら、基の定義を読み込んで重ねる。共通部品（part）を使う定義なら、
 * 共通部品を読み込んで組み込む。
 */
public final class DefinitionLoader {

  private DefinitionLoader() {}

  /**
   * ファイルから読み込む。extends と共通部品の相対パスは、そのファイルの場所から解決する。
   *
   * @throws ValidationException 帳票定義が JSON のオブジェクトでないとき、派生定義の形の誤り、または基の定義か共通部品を
   *     使えないとき
   */
  public static FormDefinition load(Path file) {
    Path directory = file.toAbsolutePath().getParent();
    return resolveJson(Json.read(file), reference -> Json.read(directory.resolve(reference).normalize()));
  }

  /**
   * JSON の文字列から帳票定義を作る（データベースや S3 に置いた帳票定義に使う）。
   *
   * @param loadBaseJson 帳票定義からの相対パスから、基の定義か共通部品の JSON の文字列を読み込む関数
   */
  public static FormDefinition fromJson(String json, Function<String, String> loadBaseJson) {
    return resolveJson(Json.parse(json), reference -> Json.parse(loadBaseJson.apply(reference)));
  }

  /**
   * 読み込んだ JSON から帳票定義を作る。派生定義なら、core の resolveDefinition と同じ順で確かめる：
   * 入れ子の深さと派生定義の形、基の定義の読み込み、基の定義が派生定義でないこと、基の定義そのものの検証。
   * 基の定義にない部品や、変えられない属性の上書きはエラーにし、基の定義にない名前の書式・文言は警告として {@link FormDefinition#resolveIssues()} に持たせる。
   *
   * @param loadBase 帳票定義からの相対パスから、基の定義か共通部品の JSON を読み込む関数
   * @throws ValidationException 派生定義の形の誤り、または基の定義・共通部品・部品の上書きを使えないとき（reference.*・part.* のコード）
   */
  public static FormDefinition resolve(JsonObject input, Function<String, JsonObject> loadBase) {
    return resolveJson(input.asMap(), reference -> loadBase.apply(reference).asMap());
  }

  /**
   * JSON を読み込んだままの値から帳票定義を作る。派生定義でなければ、形を確かめずにそのまま包む
   * （形の誤りは検証で schema.invalid として返す）。オブジェクトでなければ包めないので、その問題を返す。
   */
  private static FormDefinition resolveJson(Object input, Function<String, Object> loadBase) {
    if (!PaperloomValidator.isVariant(input)) {
      if (!(input instanceof Map<?, ?>)) {
        throw new ValidationException("帳票定義", PaperloomValidator.validateDefinitionJson(input));
      }
      return resolveParts(JsonObject.of(input), "", loadBase);
    }
    JsonObject variant = JsonObject.of(input);
    List<Issue> issues = PaperloomValidator.validateVariant(variant);
    if (PaperloomValidator.hasErrors(issues)) {
      throw new ValidationException("派生定義", issues);
    }
    FormDefinition base = loadBase(variant.string("extends"), loadBase);
    ComponentOverrides.Result components = ComponentOverrides.resolve(base.body(), variant.entries("overrides"));
    List<Issue> overrideIssues = new ArrayList<>(unusedOverrides(base.json(), variant));
    overrideIssues.addAll(components.issues());
    if (PaperloomValidator.hasErrors(overrideIssues)) {
      throw new ValidationException("派生定義", overrideIssues);
    }
    return new FormDefinition(
        applyVariant(base.json(), variant), overrideIssues, base.parts(), components.overrides());
  }

  /**
   * 共通部品を使う場所があれば、組み込む。形の誤りがある定義は組み込めないので、そのまま包む（誤りは検証が返す）。
   *
   * @param directory この帳票定義のフォルダ（読み込んだ帳票定義のファイルから。直下なら空文字）
   */
  private static FormDefinition resolveParts(JsonObject definition, String directory, Function<String, Object> load) {
    if (!PartTree.containsUse(definition.asMap()) || !needsOnlyParts(definition)) {
      return new FormDefinition(definition);
    }
    PartExpander.Result result = PartExpander.expand(definition, directory, load);
    if (!result.issues().isEmpty()) {
      throw new ValidationException("共通部品", result.issues());
    }
    return new FormDefinition(result.definition(), List.of(), result.parts(), List.of());
  }

  /** 形の検証を通り、共通部品を組み込んでいないことだけが問題か（part.unresolved は、形の検証の後にだけ出る）。 */
  private static boolean needsOnlyParts(JsonObject definition) {
    return PaperloomValidator.validateDefinition(definition).stream()
        .anyMatch(issue -> issue.code().equals("part.unresolved"));
  }

  /** 基の定義を読み込み、基にできるものか確かめる。 */
  private static FormDefinition loadBase(String reference, Function<String, Object> loadBase) {
    Object base;
    try {
      base = loadBase.apply(reference);
    } catch (RuntimeException error) {
      throw failure("reference.extends_not_found", "基の帳票定義「" + reference + "」を読み込めません：" + error.getMessage());
    }
    // extends が null の定義も派生定義として扱う（core の isVariantInput と同じく、項目があるかで決める）。
    if (PaperloomValidator.isVariant(base)) {
      throw failure(
          "reference.extends_chain",
          "基の帳票定義「" + reference + "」も派生定義です。基にできるのは extends を使っていない帳票定義だけです");
    }
    // 基の定義は重ねる前に単独で検証する。派生定義が足りない文言を補えても、基の定義の誤りは基で直す（core と同じ）。
    // オブジェクトでない基の定義（配列など）も、ここで形の誤りとして数える。
    FormDefinition resolved = null;
    List<Issue> issues;
    try {
      resolved = base instanceof Map<?, ?> ? resolveParts(JsonObject.of(base), PartExpander.directoryOf(reference), loadBase) : null;
      issues = resolved == null ? PaperloomValidator.validateDefinitionJson(base) : PaperloomValidator.validateDefinition(resolved);
    } catch (ValidationException error) {
      issues = error.issues();
    }
    long errors = issues.stream().filter(Issue::isError).count();
    if (errors > 0) {
      throw failure(
          "reference.extends_base_invalid",
          "基の帳票定義「" + reference + "」にエラーが " + errors + " 件あります。先に基の定義を直してください");
    }
    return resolved;
  }

  private static ValidationException failure(String code, String message) {
    return new ValidationException("派生定義", List.of(Issue.error(code, "/extends", message)));
  }

  /** 基の定義にない名前の書式・文言は、本体から参照されないので使われない（名前の書き誤りを見つける）。 */
  private static List<Issue> unusedOverrides(JsonObject base, JsonObject variant) {
    List<Issue> issues = new ArrayList<>();
    for (String name : variant.entries("formats").keySet()) {
      if (!base.entries("formats").containsKey(name)) {
        issues.add(Issue.warning("reference.unused_override", "/formats/" + name,
            "書式「" + name + "」は基の帳票定義の formats にないため、使われません"));
      }
    }
    for (String name : variant.entries("texts").keySet()) {
      if (!base.entries("texts").containsKey(name)) {
        issues.add(Issue.warning("reference.unused_override", "/texts/" + name,
            "文言「" + name + "」は基の帳票定義の texts にないため、使われません"));
      }
    }
    return issues;
  }

  /** 基の定義に派生定義を重ねる。書式と文言は名前ごと、部品（overrides）は id ごとに置き換え、それ以外は基の定義のまま使う。 */
  static JsonObject applyVariant(JsonObject base, JsonObject variant) {
    return base.with("$schema", null)
        .with("id", variant.raw("id"))
        .with("version", variant.raw("version"))
        .with("title", variant.raw("title"))
        .with("description", variant.has("description") ? variant.raw("description") : base.raw("description"))
        .with("font", variant.has("font") ? variant.raw("font") : base.raw("font"))
        .with("formats", merged(base.entries("formats"), variant.entries("formats")))
        .with("texts", merged(base.entries("texts"), variant.entries("texts")))
        .with("body", ComponentOverrides.apply(base.object("body"), variant.entries("overrides")));
  }

  private static Map<String, Object> merged(Map<String, Object> base, Map<String, Object> override) {
    Map<String, Object> result = new LinkedHashMap<>(base);
    result.putAll(override);
    return result;
  }
}
