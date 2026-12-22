package dev.paperloom.pdf.validation.schema;

import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.JsonPointer;
import dev.paperloom.pdf.validation.PaperloomValidator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 帳票定義の形（JSON Schema）を確かめる。帳票定義の形式の JSON Schema を同梱して使う。
 *
 * <p>スキーマで使っている語だけを扱う：type・properties・required・additionalProperties・propertyNames・
 * items・minItems・maxItems・enum・const・minimum・maximum・exclusiveMinimum・minLength・maxLength・
 * pattern・anyOf・oneOf・$ref。
 *
 * <p>部品のように type などの値で形が決まる組み合わせ（oneOf）は、その値に合う形だけで確かめ、
 * 分かりやすい問題を返す。数と文字列の制約は {@link SchemaScalarRules}、型と値の書き表し方は {@link SchemaTypes}。
 */
public final class SchemaValidator {

  private static final Map<String, SchemaValidator> CACHE = new ConcurrentHashMap<>();

  private final Map<String, Object> root;
  private final String code;

  private SchemaValidator(Map<String, Object> root, String code) {
    this.root = root;
    this.code = code;
  }

  /**
   * 同梱のスキーマ。
   *
   * @param resource スキーマのファイル名（form-definition.schema.json など）
   * @param code 問題のコード（schema.invalid・data.invalid）
   */
  public static SchemaValidator of(String resource, String code) {
    return CACHE.computeIfAbsent(resource + "|" + code, key -> new SchemaValidator(load(resource), code));
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> load(String resource) {
    return (Map<String, Object>) Json.readResource(PaperloomValidator.class, resource);
  }

  public List<Issue> validate(Object instance) {
    List<Issue> issues = new ArrayList<>();
    check(root, instance, "", issues);
    return issues;
  }

  @SuppressWarnings("unchecked")
  private void check(Map<String, Object> schema, Object value, String path, List<Issue> issues) {
    if (schema.containsKey("$ref")) {
      check(resolve((String) schema.get("$ref")), value, path, issues);
      return;
    }
    if (schema.containsKey("oneOf") || schema.containsKey("anyOf")) {
      List<Object> branches = (List<Object>) schema.getOrDefault("oneOf", schema.get("anyOf"));
      checkUnion(branches, value, path, issues);
      return;
    }
    if (schema.containsKey("type") && !SchemaTypes.matchesType(schema.get("type"), value)) {
      issues.add(Issue.error(code, path, SchemaTypes.typeName(schema.get("type")) + "を指定してください（" + SchemaTypes.describe(value) + " が書かれています）"));
      return;
    }
    if (schema.containsKey("const") && !SchemaTypes.sameValue(schema.get("const"), value)) {
      issues.add(Issue.error(code, path, "「" + schema.get("const") + "」にしてください"));
      return;
    }
    if (schema.containsKey("enum") && ((List<Object>) schema.get("enum")).stream().noneMatch(item -> SchemaTypes.sameValue(item, value))) {
      String options = ((List<Object>) schema.get("enum")).stream().map(String::valueOf).collect(Collectors.joining("・"));
      issues.add(Issue.error(code, path, "次のどれかにしてください：" + options + "（" + SchemaTypes.describe(value) + " が書かれています）"));
      return;
    }
    if (value instanceof Number number) {
      SchemaScalarRules.checkNumber(schema, number.doubleValue(), path, code, issues);
    } else if (value instanceof String text) {
      SchemaScalarRules.checkString(schema, text, path, code, issues);
    } else if (value instanceof List<?> list) {
      checkArray(schema, (List<Object>) list, path, issues);
    } else if (value instanceof Map<?, ?> map) {
      checkObject(schema, (Map<String, Object>) map, path, issues);
    }
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> resolve(String reference) {
    if (!reference.startsWith("#/$defs/")) {
      throw new IllegalStateException("扱えない参照です：" + reference);
    }
    return (Map<String, Object>) ((Map<String, Object>) root.get("$defs")).get(reference.substring("#/$defs/".length()));
  }

  /**
   * 組み合わせ（oneOf・anyOf）。値で形が決まる組み合わせ（判別子）なら、その形だけで確かめる。
   * それ以外は、どれか1つに合えばよい。どれにも合わなければ、問題の最も少ない形の問題を返す。
   */
  @SuppressWarnings("unchecked")
  private void checkUnion(List<Object> branches, Object value, String path, List<Issue> issues) {
    List<Map<String, Object>> resolved = new ArrayList<>();
    for (Object branch : branches) {
      Map<String, Object> schema = (Map<String, Object>) branch;
      resolved.add(schema.containsKey("$ref") ? resolve((String) schema.get("$ref")) : schema);
    }
    String discriminator = SchemaDiscriminator.of(resolved);
    if (discriminator != null && value instanceof Map<?, ?> map) {
      Object tag = map.get(discriminator);
      for (Map<String, Object> branch : resolved) {
        if (SchemaTypes.sameValue(SchemaDiscriminator.constOf(branch, discriminator), tag)) {
          check(branch, value, path, issues);
          return;
        }
      }
      String options =
          resolved.stream().map(branch -> String.valueOf(SchemaDiscriminator.constOf(branch, discriminator))).collect(Collectors.joining("、"));
      issues.add(Issue.error(code, JsonPointer.append(path, discriminator), discriminator + " には " + options + " のいずれかを指定してください"));
      return;
    }
    List<Issue> best = null;
    for (Map<String, Object> branch : resolved) {
      if (branch.containsKey("type") && !SchemaTypes.matchesType(branch.get("type"), value)) {
        continue;
      }
      List<Issue> attempt = new ArrayList<>();
      check(branch, value, path, attempt);
      if (attempt.isEmpty()) {
        return;
      }
      if (best == null || attempt.size() < best.size()) {
        best = attempt;
      }
    }
    if (best != null) {
      issues.addAll(best);
      return;
    }
    String types =
        resolved.stream()
            .map(branch -> branch.containsKey("type") ? SchemaTypes.typeName(branch.get("type")) : "値")
            .distinct()
            .collect(Collectors.joining("か"));
    issues.add(Issue.error(code, path, types + "を指定してください（" + SchemaTypes.describe(value) + " が書かれています）"));
  }

  @SuppressWarnings("unchecked")
  private void checkArray(Map<String, Object> schema, List<Object> list, String path, List<Issue> issues) {
    if (schema.get("minItems") instanceof Number minimum && list.size() < minimum.intValue()) {
      issues.add(Issue.error(code, path, minimum.intValue() + " 個以上にしてください"));
    }
    if (schema.get("maxItems") instanceof Number maximum && list.size() > maximum.intValue()) {
      issues.add(Issue.error(code, path, maximum.intValue() + " 個以下にしてください"));
    }
    if (schema.get("items") instanceof Map<?, ?> items) {
      for (int index = 0; index < list.size(); index++) {
        check((Map<String, Object>) items, list.get(index), JsonPointer.append(path, index), issues);
      }
    }
  }

  @SuppressWarnings("unchecked")
  private void checkObject(Map<String, Object> schema, Map<String, Object> object, String path, List<Issue> issues) {
    Map<String, Object> properties =
        schema.get("properties") instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    if (schema.get("required") instanceof List<?> required) {
      for (Object key : required) {
        if (!object.containsKey((String) key)) {
          issues.add(Issue.error(code, JsonPointer.append(path, key), "必須の項目がありません：" + key));
        }
      }
    }
    Object additional = schema.get("additionalProperties");
    List<String> unknown = new ArrayList<>();
    for (Map.Entry<String, Object> entry : object.entrySet()) {
      String key = entry.getKey();
      String childPath = JsonPointer.append(path, key);
      if (schema.get("propertyNames") instanceof Map<?, ?> names
          && names.get("pattern") instanceof String pattern
          && !SchemaScalarRules.pattern(pattern).matcher(key).find()) {
        issues.add(Issue.error(code, childPath, "名前は英字で始まり、英数字と _ だけを使ってください（「" + key + "」）"));
        // 使えない名前の下の値は、名前を直すまで確かめない（core の zod と同じ）。1つの書き誤りを重ねて知らせない。
        continue;
      }
      if (properties.containsKey(key)) {
        check((Map<String, Object>) properties.get(key), entry.getValue(), childPath, issues);
      } else if (additional instanceof Map<?, ?> additionalSchema) {
        check((Map<String, Object>) additionalSchema, entry.getValue(), childPath, issues);
      } else if (Boolean.FALSE.equals(additional)) {
        unknown.add(key);
      }
    }
    if (!unknown.isEmpty()) {
      issues.add(Issue.error(code, path, "仕様にない項目です：" + String.join("、", unknown)));
    }
  }
}
