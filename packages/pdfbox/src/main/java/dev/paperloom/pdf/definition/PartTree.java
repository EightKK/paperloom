package dev.paperloom.pdf.definition;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.JsonPointer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/** 共通部品を使う場所（part）を含んだままの、部品の木をたどる（core の validation/parts/part-tree.ts と同じ）。 */
public final class PartTree {

  /** 部品と、その場所。 */
  public record Visit(JsonObject node, String path) {}

  /** 値への参照と、その場所。 */
  public record Reference(String reference, String path) {}

  private PartTree() {}

  /** 共通部品を使う場所か。 */
  public static boolean isUse(JsonObject node) {
    return "part".equals(node.raw("type"));
  }

  /** すべての部品を、親から子の順でたどる。形の検証を通った部品に使う。 */
  public static List<Visit> walk(JsonObject node, String path) {
    List<Visit> visits = new ArrayList<>();
    collect(node, path, visits);
    return visits;
  }

  /** 共通部品を使う場所があるか。形を確かめる前の値も渡せるように、再帰を使わずに調べる。 */
  static boolean containsUse(Object definition) {
    Deque<Object> rest = new ArrayDeque<>();
    if (definition instanceof Map<?, ?> root && root.get("body") != null) {
      rest.push(root.get("body"));
    }
    while (!rest.isEmpty()) {
      if (rest.pop() instanceof Map<?, ?> node) {
        if ("part".equals(node.get("type"))) {
          return true;
        }
        if (node.get("children") instanceof List<?> children) {
          children.stream().filter(child -> child != null).forEach(rest::push);
        }
      }
    }
    return false;
  }

  /** 部品の中の、値への参照（field、when の中の field、共通部品に渡す fields）。 */
  public static List<Reference> references(Visit visit) {
    JsonObject node = visit.node();
    List<Reference> references = new ArrayList<>();
    if (node.has("field")) {
      references.add(new Reference(node.string("field"), visit.path() + "/field"));
    }
    if (node.has("when")) {
      addCondition(node.object("when"), visit.path() + "/when", references);
    }
    if (isUse(node)) {
      node.entries("fields")
          .forEach(
              (name, value) ->
                  references.add(new Reference((String) value, JsonPointer.append(visit.path() + "/fields", name))));
    }
    return references;
  }

  private static void collect(JsonObject node, String path, List<Visit> visits) {
    visits.add(new Visit(node, path));
    List<JsonObject> children = node.objects("children");
    for (int index = 0; index < children.size(); index++) {
      collect(children.get(index), path + "/children/" + index, visits);
    }
  }

  private static void addCondition(JsonObject condition, String path, List<Reference> references) {
    if (condition.has("field")) {
      references.add(new Reference(condition.string("field"), path + "/field"));
    }
    for (String group : List.of("all", "any")) {
      List<JsonObject> items = condition.objects(group);
      for (int index = 0; index < items.size(); index++) {
        addCondition(items.get(index), path + "/" + group + "/" + index, references);
      }
    }
    if (condition.has("not")) {
      addCondition(condition.object("not"), path + "/not", references);
    }
  }
}
