package dev.paperloom.pdf.validation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.schema.EcmaPatterns;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 帳票定義の検証のうち、Java の実装に固有の振る舞い。深い入れ子で例外を投げないこと（関数の呼び重ねの深さ）、
 * JSON のオブジェクトの名前の並び、形の誤った定義の読み込みを確かめる。
 *
 * <p>検証の結果そのもの（重さ・コード・場所・文）は、core と同じ入力と期待値（test/parity/definition-rules.json）で
 * {@link DefinitionRulesParityTest} が確かめる。
 */
class DefinitionRulesTest {

  private static final String SINGLE =
      """
      {"formatVersion":1,"id":"t","version":1,"title":"t",
       "paper":{"widthMm":%s,"heightMm":%s,"marginMm":%s},"pagination":{"mode":"single"},
       "inputs":{"values":{"code":{"type":"string"}}},
       "body":%s}
      """;

  // ---- 入れ子の深さ ----

  @Test
  void ちょうど_100_段までは検証できる() {
    // 帳票定義が1段目、body が2段目、k 段目の box の children は 2k+3 段目。48 段目の box の children に置いた text が 100 段目。
    assertEquals(List.of(), summary(PaperloomValidator.validateDefinitionJson(nestedBoxes(48, text(false)))));
  }

  @Test
  void _100_段を超えると最初に深すぎた場所を1件だけ知らせる() {
    List<Issue> issues = PaperloomValidator.validateDefinitionJson(nestedBoxes(48, text(true)));
    assertEquals(List.of("schema.invalid " + boxPath(48) + "/children/0/when"), summary(issues));
    assertEquals("入れ子が深すぎます（100 段まで）", issues.get(0).message());
  }

  @ParameterizedTest
  @ValueSource(ints = {600, 20000})
  void 深い入れ子でも例外を投げない(int count) {
    List<Issue> issues = assertDoesNotThrow(() -> PaperloomValidator.validateDefinitionJson(nestedBoxes(count, null)));
    assertEquals(List.of("schema.invalid " + boxPath(49) + "/children"), summary(issues));
  }

  @Test
  void 配列の添字のような名前は先にたどる() {
    // core（JavaScript）のオブジェクトは "1" のような名前を先に並べるので、同じ順にたどって同じ場所を返す。
    Map<String, Object> definition = new LinkedHashMap<>();
    definition.put("b", deep(150));
    definition.put("1", deep(150));
    assertEquals(
        List.of("schema.invalid /1" + "/0".repeat(99)), summary(PaperloomValidator.validateDefinitionJson(definition)));
  }

  @Test
  void 派生定義も形を確かめる前に入れ子の深さを確かめる() {
    Map<String, Object> variant = new LinkedHashMap<>();
    variant.put("formatVersion", 1);
    variant.put("id", "labelEn");
    variant.put("version", 1);
    variant.put("title", "Label");
    variant.put("extends", "./label-v1.json");
    variant.put("texts", Map.of("title", deep(200)));
    ValidationException error =
        assertThrows(
            ValidationException.class,
            () -> DefinitionLoader.resolve(JsonObject.of(variant), reference -> { throw new IllegalStateException("呼ばれないはず"); }));
    assertEquals(List.of("schema.invalid /texts/title" + "/0".repeat(98)), summary(error.issues()));
  }

  // ---- 値の形（ECMAScript の正規表現と同じく、$ は入力の終わりにだけ合う） ----

  @Test
  void 正規表現の_$_だけを入力の終わりに置き換える() {
    assertEquals("^\\$?[A-Za-z][$]*\\z", EcmaPatterns.toJava("^\\$?[A-Za-z][$]*$"));
  }

  // ---- 形の誤った定義（読み込みで例外にしない） ----

  @ParameterizedTest
  @ValueSource(
      strings = {
        "\"inputs\":[]",
        "\"inputs\":{\"lists\":{\"items\":5}}",
        "\"inputs\":{\"lists\":{\"items\":{\"fields\":{},\"detailWhen\":\"x\"}}}",
        "\"inputs\":{\"lists\":[]}",
        "\"inputs\":{\"lists\":{\"items\":{\"fields\":{},\"detailWhen\":null}}}"
      })
  void 形の誤った_inputs_は読み込めて形の誤りとして知らせる(String inputs) {
    String json =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":100,"heightMm":50,"marginMm":5},"pagination":{"mode":"single"},%s,
         "body":{"type":"box","children":[]}}
        """
            .formatted(inputs);
    FormDefinition definition = assertDoesNotThrow(() -> DefinitionLoader.fromJson(json, reference -> null));
    List<String> codes = PaperloomValidator.validateDefinition(definition).stream().map(Issue::code).distinct().toList();
    assertEquals(List.of("schema.invalid"), codes);
  }

  @Test
  void オブジェクトでない帳票定義は形の誤りとして知らせる() {
    ValidationException error =
        assertThrows(ValidationException.class, () -> DefinitionLoader.fromJson("[]", reference -> null));
    assertEquals(List.of("schema.invalid "), summary(error.issues()));
  }

  // ---- 道具 ----

  private static List<String> summary(List<Issue> issues) {
    return issues.stream().map(issue -> issue.code() + " " + issue.path()).toList();
  }

  private static Map<String, Object> text(boolean withCondition) {
    Map<String, Object> text = new LinkedHashMap<>(Map.of("type", "text", "text", "A", "xMm", 0, "yMm", 0, "widthMm", 5, "heightMm", 5));
    if (withCondition) {
      text.put("when", Map.of("field", "code", "isEmpty", false));
    }
    return text;
  }

  /** body の box の中に box を count 段入れ子にする。最も内側の box の children に innermost を置く。 */
  @SuppressWarnings("unchecked")
  private static Map<String, Object> nestedBoxes(int count, Map<String, Object> innermost) {
    Map<String, Object> definition =
        (Map<String, Object>) Json.parse(SINGLE.formatted(100, 50, 5, "{\"type\":\"box\",\"children\":[]}"));
    List<Object> children = (List<Object>) ((Map<String, Object>) definition.get("body")).get("children");
    for (int index = 0; index < count; index++) {
      Map<String, Object> box = new LinkedHashMap<>();
      box.put("type", "box");
      box.put("xMm", 0);
      box.put("yMm", 0);
      box.put("widthMm", 10);
      box.put("heightMm", 10);
      List<Object> inner = new ArrayList<>();
      box.put("children", inner);
      children.add(box);
      children = inner;
    }
    if (innermost != null) {
      children.add(innermost);
    }
    return definition;
  }

  private static String boxPath(int count) {
    return "/body/children/0" + "/children/0".repeat(count - 1);
  }

  /** count 段の入れ子の配列（いちばん内側は文字列）。 */
  private static Object deep(int count) {
    Object value = "x";
    for (int index = 0; index < count; index++) {
      value = List.of(value);
    }
    return value;
  }
}
