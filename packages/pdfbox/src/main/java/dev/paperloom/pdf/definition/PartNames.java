package dev.paperloom.pdf.definition;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.values.FieldReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 共通部品の中の名前（id・書式・文言・項目）を、使う側の帳票での名前に読み替える（core の
 * validation/parts/rename-names.ts と同じ）。同じ共通部品を2か所で使っても、別の帳票の名前と重ならないようにする。
 *
 * @param namespace 使う場所の id。共通部品の中の名前の前に付ける
 * @param fields 共通部品の項目名と、渡す値（使う側の項目名か $text.名前）
 */
record PartNames(String namespace, Map<String, Object> fields) {

  /** 例：shipTo と postal から shipTo_postal。 */
  static String join(String namespace, String name) {
    return namespace + "_" + name;
  }

  /** 部品と、その子の中の名前を読み替える。中の共通部品は、先に展開しておく。 */
  Map<String, Object> rename(JsonObject node) {
    Map<String, Object> renamed = new LinkedHashMap<>(node.asMap());
    if (node.has("id")) {
      renamed.put("id", join(namespace, node.string("id")));
    }
    if (node.has("field")) {
      renamed.put("field", renameReference(node.string("field")));
    }
    if (node.raw("format") instanceof String format) {
      renamed.put("format", join(namespace, format));
    }
    if (node.has("when")) {
      renamed.put("when", renameCondition(node.object("when")));
    }
    if (node.has("children")) {
      renamed.put("children", node.objects("children").stream().map(this::rename).toList());
    }
    return renamed;
  }

  private Map<String, Object> renameCondition(JsonObject condition) {
    Map<String, Object> renamed = new LinkedHashMap<>(condition.asMap());
    if (condition.has("field")) {
      renamed.put("field", renameReference(condition.string("field")));
    }
    for (String group : List.of("all", "any")) {
      if (condition.has(group)) {
        List<Object> items = new ArrayList<>();
        condition.objects(group).forEach(item -> items.add(renameCondition(item)));
        renamed.put(group, items);
      }
    }
    if (condition.has("not")) {
      renamed.put("not", renameCondition(condition.object("not")));
    }
    return renamed;
  }

  /** $page・$record・$copy は、使う帳票の値をそのまま参照する。 */
  private Object renameReference(String reference) {
    FieldReference parsed = FieldReference.parse(reference);
    if (parsed != null && parsed.kind() == FieldReference.Kind.VALUE) {
      return fields.getOrDefault(parsed.name(), reference);
    }
    if (parsed != null && parsed.kind() == FieldReference.Kind.TEXT) {
      return "$text." + join(namespace, parsed.name());
    }
    return reference;
  }
}
