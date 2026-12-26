package dev.paperloom.pdf.definition;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.JsonPointer;
import dev.paperloom.pdf.validation.schema.SchemaProperties;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 派生定義の部品の上書き（overrides）。基の帳票定義の部品を id で指定して、位置と大きさ・文字の大きさ・画像だけを変える
 * （core の validation/resolve-overrides.ts と definition/component-override.ts と同じ規則）。
 */
final class ComponentOverrides {

  private static final String OVERRIDES_PATH = "/overrides";

  /** 基の帳票定義と突き合わせた結果。 */
  record Result(List<Issue> issues, List<ResolvedOverride> overrides) {}

  private ComponentOverrides() {}

  /**
   * 基にない部品と、その部品では変えられない属性をエラーにする。
   *
   * @param body 共通部品を組み込んで、検証を通った基の帳票定義の本体
   * @param overrides 部品の id ごとの、変える属性。形の検証を通ったもの
   */
  static Result resolve(JsonObject body, Map<String, Object> overrides) {
    Map<String, PartTree.Visit> places = new HashMap<>();
    PartTree.walk(body, "/body").stream()
        .filter(visit -> visit.node().has("id"))
        .forEach(visit -> places.put(visit.node().string("id"), visit));
    Result result = new Result(new ArrayList<>(), new ArrayList<>());
    overrides.forEach(
        (componentId, override) -> {
          PartTree.Visit place = places.get(componentId);
          if (place == null) {
            result.issues().add(unknownComponent(componentId));
          } else {
            resolveOne(componentId, place, JsonObject.of(override), result);
          }
        });
    return result;
  }

  /** 部品の木の、id が一致する部品の属性を置き換える。元の木は変えない。 */
  static Map<String, Object> apply(JsonObject component, Map<String, Object> overrides) {
    Map<String, Object> result = new LinkedHashMap<>(component.asMap());
    if (component.has("id") && overrides.get(component.string("id")) instanceof Map<?, ?> override) {
      result.putAll(JsonObject.of(override).asMap());
    }
    if (component.has("children")) {
      result.put("children", component.objects("children").stream().map(child -> (Object) apply(child, overrides)).toList());
    }
    return result;
  }

  /** 書いた順ではなく、形式で決まった項目の順に確かめる。core（zod が項目の順にそろえる）と問題の順を合わせる。 */
  private static void resolveOne(String componentId, PartTree.Visit place, JsonObject override, Result result) {
    for (String attribute : SchemaProperties.ofOverride()) {
      if (!override.has(attribute)) {
        continue;
      }
      String reason = reasonNotAllowed(place.node(), attribute);
      if (reason == null) {
        Object before = place.node().raw(attribute);
        result.overrides().add(new ResolvedOverride(componentId, place.path(), attribute, before, override.raw(attribute)));
      } else {
        result.issues().add(notAllowed(componentId, attribute, reason));
      }
    }
  }

  private static String reasonNotAllowed(JsonObject component, String attribute) {
    String type = component.string("type");
    if (!SchemaProperties.ofComponent(type).contains(attribute)) {
      return type + " にはない項目です";
    }
    // 画像を選ぶ値の参照（field）を、決めた画像に置き換えることになる。参照先は派生定義では変えられない。
    return attribute.equals("src") && component.has("field") ? "印字データの値で選ぶ画像です" : null;
  }

  private static Issue unknownComponent(String componentId) {
    return Issue.error(
        "reference.unknown_component",
        JsonPointer.append(OVERRIDES_PATH, componentId),
        "id が「" + componentId + "」の部品は、基の帳票定義にありません。共通部品の中の部品は「使う場所の id_部品の id」と書いてください");
  }

  private static Issue notAllowed(String componentId, String attribute, String reason) {
    return Issue.error(
            "reference.override_not_allowed",
            JsonPointer.append(JsonPointer.append(OVERRIDES_PATH, componentId), attribute),
            "部品「" + componentId + "」の " + attribute + " は変えられません（" + reason + "）")
        .withComponentId(componentId);
  }
}
