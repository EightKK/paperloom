package dev.paperloom.pdf.validation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 帳票定義の検証のうち、core（TypeScript）と結果をそろえる規則。期待値は core の同じ規則のテスト
 * （paper-area・input-limits・nesting-depth・resolve-definition など）と同じコードと場所にする。
 */
class DefinitionRulesTest {

  private static final String SINGLE =
      """
      {"formatVersion":1,"id":"t","version":1,"title":"t",
       "paper":{"widthMm":%s,"heightMm":%s,"marginMm":%s},"pagination":{"mode":"single"},
       "inputs":{"values":{"code":{"type":"string"}}},
       "body":%s}
      """;

  // ---- 描ける領域のない用紙（余白が大きすぎる） ----

  @Test
  void 余白が用紙の高さの半分以上なら余白の誤りだけを知らせる() {
    String flow =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":100,"heightMm":50,"marginMm":30},"pagination":{"mode":"flow"},"inputs":{},
         "body":{"type":"stack","children":[{"type":"text","text":"A"}]}}
        """;
    List<Issue> issues = validate(flow);
    assertEquals(List.of("layout.out_of_bounds /paper/marginMm"), summary(issues));
    assertEquals(
        "余白（marginMm）が用紙の幅か高さの半分以上あり、描ける領域がありません（用紙 100×50mm、余白 30mm）。marginMm を小さくしてください",
        issues.get(0).message());
  }

  @Test
  void 描ける領域がなければ_body_の大きさと省略した大きさの方向のはみ出しは比べない() {
    // 幅 100 - 2×30 = 40mm はあり、高さ 50 - 60 = -10mm はない。body の子の下端は比べず、右端は比べる。
    String body =
        """
        {"type":"box","children":[
          {"type":"text","text":"A","xMm":0,"yMm":0,"widthMm":50,"heightMm":5}]}""";
    assertEquals(
        List.of("layout.out_of_bounds /paper/marginMm", "layout.out_of_bounds /body/children/0"),
        summary(validate(SINGLE.formatted(100, 50, 30, body))));
    String sized = "{\"type\":\"box\",\"widthMm\":30,\"heightMm\":30,\"children\":[]}";
    assertEquals(List.of("layout.out_of_bounds /paper/marginMm"), summary(validate(SINGLE.formatted(100, 50, 30, sized))));
  }

  @Test
  void 描ける領域がなければラベルの並びのはみ出しは比べない() {
    String labels =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":100,"heightMm":50,"marginMm":30},
         "pagination":{"mode":"labelSheet","labelWidthMm":20,"labelHeightMm":10,"columns":2,"rows":2},"inputs":{},
         "body":{"type":"box","widthMm":30,"children":[]}}
        """;
    // ラベル1枚（20mm）より大きい body は、描ける領域がなくても知らせる。
    assertEquals(
        List.of("layout.out_of_bounds /paper/marginMm", "layout.out_of_bounds /body"), summary(validate(labels)));
  }

  @Test
  void 余白を引いた領域の小数の誤差では_body_をはみ出しにしない() {
    // 30.4 - 3.3 × 2 は 23.799999999999997 になる。
    String body = "{\"type\":\"box\",\"widthMm\":23.8,\"heightMm\":10,\"children\":[]}";
    assertEquals(List.of(), summary(validate(SINGLE.formatted(30.4, 30, 3.3, body))));
    String tooWide = "{\"type\":\"box\",\"widthMm\":23.82,\"heightMm\":10,\"children\":[]}";
    List<Issue> issues = validate(SINGLE.formatted(30.4, 30, 3.3, tooWide));
    assertEquals(List.of("layout.out_of_bounds /body"), summary(issues));
    assertEquals("body の box が、用紙の描ける領域（23.8×23.4mm）より大きくなっています", issues.get(0).message());
  }

  // ---- inputs の min と max ----

  @Test
  void 数値の項目の_min_が_max_より大きければ形の誤りにする() {
    String definition =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":210,"heightMm":297,"marginMm":10},"pagination":{"mode":"flow"},
         "inputs":{"values":{"qty":{"type":"number","min":10,"max":1.5},"ok":{"type":"number","min":1,"max":1}},
                   "lists":{"lines":{"fields":{"amount":{"type":"number","min":0.5,"max":-1}}}}},
         "body":{"type":"stack","children":[]}}
        """;
    List<Issue> issues = validate(definition);
    assertEquals(
        List.of("schema.invalid /inputs/values/qty/min", "schema.invalid /inputs/lists/lines/fields/amount/min"),
        summary(issues));
    assertEquals("min（10）が max（1.5）より大きくなっています。min は max 以下にしてください", issues.get(0).message());
  }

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

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"type\":\"rect\",\"xMm\":0,\"yMm\":0,\"widthMm\":5,\"heightMm\":5,\"fill\":\"#000000\\n\"}",
        "{\"type\":\"box\",\"id\":\"a\\n\",\"xMm\":0,\"yMm\":0,\"widthMm\":5,\"heightMm\":5,\"children\":[]}",
        "{\"type\":\"image\",\"src\":\"bg.png\\n\",\"xMm\":0,\"yMm\":0,\"widthMm\":5,\"heightMm\":5}",
        "{\"type\":\"text\",\"field\":\"code\\n\",\"xMm\":0,\"yMm\":0,\"widthMm\":5,\"heightMm\":5}"
      })
  void 終わりに改行のある値は形の誤りにする(String component) {
    String body = "{\"type\":\"box\",\"children\":[" + component + "]}";
    List<String> codes = summary(validate(SINGLE.formatted(100, 50, 5, body)));
    assertEquals(List.of("schema.invalid"), codes.stream().map(code -> code.split(" ")[0]).distinct().toList());
  }

  @Test
  void 文言の名前の終わりに改行があれば形の誤りにする() {
    String definition =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t","texts":{"title\\n":"題"},
         "paper":{"widthMm":100,"heightMm":50,"marginMm":5},"pagination":{"mode":"single"},"inputs":{},
         "body":{"type":"box","children":[]}}
        """;
    assertEquals(List.of("schema.invalid /texts/title\n"), summary(validate(definition)));
  }

  @Test
  void 派生定義の_extends_の終わりに改行があれば形の誤りにする() {
    String variant =
        """
        {"formatVersion":1,"extends":"base.json\\n","id":"v","version":1,"title":"v"}
        """;
    ValidationException error =
        assertThrows(ValidationException.class, () -> DefinitionLoader.fromJson(variant, reference -> "{}"));
    assertEquals(List.of("schema.invalid /extends"), summary(error.issues()));
  }

  @Test
  void 正規表現の_$_だけを入力の終わりに置き換える() {
    assertEquals("^\\$?[A-Za-z][$]*\\z", EcmaPatterns.toJava("^\\$?[A-Za-z][$]*$"));
  }

  // ---- 表示の条件 ----

  @Test
  void 条件の_equals_に_null_を書ける() {
    // null は空と等しい。has は null を「ない」とみなすので、比べ方がないとしていた（core は !== undefined で数える）。
    String body =
        """
        {"type":"box","children":[
          {"type":"text","text":"A","xMm":0,"yMm":0,"widthMm":5,"heightMm":5,"when":{"field":"code","equals":null}},
          {"type":"text","text":"B","xMm":0,"yMm":5,"widthMm":5,"heightMm":5,
           "when":{"not":{"field":"code","notEquals":null}}},
          {"type":"text","text":"C","xMm":0,"yMm":10,"widthMm":5,"heightMm":5,
           "when":{"field":"code","equals":null,"isEmpty":true}}]}""";
    assertEquals(List.of("schema.exactly_one_of /body/children/2/when"), summary(validate(SINGLE.formatted(100, 50, 5, body))));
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

  @Test
  void 派生定義をそのまま検証すると重ねてから検証するよう案内する() {
    JsonObject variant = Json.parseObject("{\"formatVersion\":1,\"extends\":\"base.json\",\"id\":\"v\",\"version\":1,\"title\":\"v\"}");
    assertEquals(List.of("reference.extends_unresolved /extends"), summary(PaperloomValidator.validateDefinition(variant)));
  }

  // ---- 道具 ----

  private static List<Issue> validate(String json) {
    return PaperloomValidator.validateDefinition(Json.parseObject(json));
  }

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
