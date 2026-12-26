package dev.paperloom.pdf.validation.schema;

import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.PaperloomValidator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 帳票定義の形式で書ける項目の名前。同梱の JSON Schema から読むので、形式が変わっても書き直さなくてよい。 */
public final class SchemaProperties {

  private static final String DEFINITIONS = "#/$defs/";
  private static final Map<String, Set<String>> BY_COMPONENT = readComponents();
  private static final List<String> OVERRIDE =
      List.copyOf(
          read("form-variant.schema.json")
              .object("properties").object("overrides").object("additionalProperties").entries("properties").keySet());

  private SchemaProperties() {}

  /** 部品の種類（text・image など）に書ける項目。知らない種類なら空。 */
  public static Set<String> ofComponent(String type) {
    return BY_COMPONENT.getOrDefault(type, Set.of());
  }

  /** 派生定義の部品の上書きに書ける項目。形式で決まった順。 */
  public static List<String> ofOverride() {
    return OVERRIDE;
  }

  private static Map<String, Set<String>> readComponents() {
    JsonObject definitions = read("form-definition.schema.json").object("$defs");
    Map<String, Set<String>> result = new HashMap<>();
    for (JsonObject branch : definitions.object("PaperloomComponent").objects("oneOf")) {
      JsonObject schema =
          branch.has("$ref") ? definitions.object(branch.string("$ref").substring(DEFINITIONS.length())) : branch;
      JsonObject properties = schema.object("properties");
      result.put(properties.object("type").string("const"), new LinkedHashSet<>(properties.asMap().keySet()));
    }
    return result;
  }

  private static JsonObject read(String resource) {
    return JsonObject.of(Json.readResource(PaperloomValidator.class, resource));
  }
}
