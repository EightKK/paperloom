package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.JsonPointer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * JSON の入れ子（オブジェクトと配列）の深さを確かめる（core の validation/nesting-depth.ts と同じ規則）。
 * いちばん外側のオブジェクトを1段目と数え、上限を超える段のオブジェクトか配列を、文書の順にたどって
 * 最初に見つかった場所で schema.invalid にする。形の検証（SchemaValidator）・部品の巡回（ComponentVisit）は
 * 入れ子を再帰でたどるので、その前に確かめて、深すぎる入力で StackOverflowError を起こさないようにする。
 */
public final class NestingDepth {

  /** 入れ子の深さの上限（core の MAX_NESTING_DEPTH と同じ）。帳票定義で使う深さ（box の入れ子1段で2段）より十分大きい。 */
  static final int MAX_DEPTH = 100;

  /** 配列の添字として読める名前の上限（JavaScript の配列の長さの上限 2^32 - 1 未満）。 */
  private static final long MAX_ARRAY_INDEX = 4_294_967_294L;

  /** たどる途中のオブジェクトか配列。場所は、見つけたときだけ親をたどって作る。 */
  private record Container(Object value, int depth, Container parent, String key) {}

  private NestingDepth() {}

  /** 入れ子が深すぎる最初の場所の問題。深すぎなければ null。再帰を使わないので、どれほど深くても例外にならない。 */
  public static Issue findTooDeep(Object input) {
    if (!isContainer(input)) {
      return null;
    }
    Deque<Container> stack = new ArrayDeque<>();
    stack.push(new Container(input, 1, null, ""));
    while (!stack.isEmpty()) {
      Container current = stack.pop();
      if (current.depth() > MAX_DEPTH) {
        return Issue.error("schema.invalid", pointerOf(current), "入れ子が深すぎます（" + MAX_DEPTH + " 段まで）");
      }
      List<Container> children = childrenOf(current);
      // 文書の順にたどるため、後の子を先に積む。
      for (int index = children.size() - 1; index >= 0; index--) {
        stack.push(children.get(index));
      }
    }
    return null;
  }

  /** 子のオブジェクトと配列を、文書の順（JavaScript の Object.entries と同じ順）に並べる。 */
  private static List<Container> childrenOf(Container parent) {
    List<Container> children = new ArrayList<>();
    if (parent.value() instanceof List<?> list) {
      for (int index = 0; index < list.size(); index++) {
        addIfContainer(children, list.get(index), parent, String.valueOf(index));
      }
      return children;
    }
    // core（JavaScript）のオブジェクトは、配列の添字のような名前（"0"・"12" など）を小さい順に先に並べ、
    // その後に残りの名前を書いた順に並べる。同じ場所を返すため、Java でも同じ順にたどる。
    Map<?, ?> map = (Map<?, ?>) parent.value();
    map.keySet().stream()
        .map(String::valueOf)
        .filter(NestingDepth::isArrayIndex)
        .sorted((left, right) -> Long.compare(Long.parseLong(left), Long.parseLong(right)))
        .forEach(key -> addIfContainer(children, map.get(key), parent, key));
    for (Map.Entry<?, ?> entry : map.entrySet()) {
      String key = String.valueOf(entry.getKey());
      if (!isArrayIndex(key)) {
        addIfContainer(children, entry.getValue(), parent, key);
      }
    }
    return children;
  }

  private static void addIfContainer(List<Container> children, Object value, Container parent, String key) {
    if (isContainer(value)) {
      children.add(new Container(value, parent.depth() + 1, parent, key));
    }
  }

  private static boolean isContainer(Object value) {
    return value instanceof Map<?, ?> || value instanceof List<?>;
  }

  /** 0 か、0 で始まらない数字だけの名前で、配列の添字の範囲にあるもの。 */
  private static boolean isArrayIndex(String key) {
    if (key.isEmpty() || key.length() > 10 || (key.length() > 1 && key.charAt(0) == '0')) {
      return false;
    }
    for (int index = 0; index < key.length(); index++) {
      if (key.charAt(index) < '0' || key.charAt(index) > '9') {
        return false;
      }
    }
    return Long.parseLong(key) <= MAX_ARRAY_INDEX;
  }

  private static String pointerOf(Container container) {
    List<String> keys = new ArrayList<>();
    for (Container node = container; node.parent() != null; node = node.parent()) {
      keys.add(node.key());
    }
    String path = "";
    for (int index = keys.size() - 1; index >= 0; index--) {
      path = JsonPointer.append(path, keys.get(index));
    }
    return path;
  }
}
