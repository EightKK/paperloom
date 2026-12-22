package dev.paperloom.pdf.svg;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;

/**
 * SVG の style 要素に書いた CSS の規則。.class・要素名・#id の簡単な選択子だけを扱う（子孫・子の選択子は当てない）。
 * 規則を要素に当てはめる回数に上限を設け、描くたびに数え直す（{@link #prepare}）。
 */
final class SvgStyleSheet {

  /**
   * CSS の規則を要素に当てはめる回数（規則の数 × 要素の数）の上限。数万の規則と数万の要素を書いた SVG で、
   * 時間がかかりすぎないようにする。
   */
  static final long MAX_CSS_MATCHES = 20_000_000;

  /** CSS の詳細度の、id とクラス1つの重み（要素名は 1）。 */
  private static final int ID_WEIGHT = 1_000_000;
  private static final int CLASS_WEIGHT = 1_000;

  private record CssRule(String selector, Map<String, String> declarations) {

    /** 詳細度。大きいほど優先する。扱う選択子（#id・要素名・.class）だけを数える。 */
    int specificity() {
      if (selector.startsWith("#")) {
        return ID_WEIGHT;
      }
      int classes = (int) selector.chars().filter(letter -> letter == '.').count();
      boolean named = !selector.startsWith(".") && !selector.startsWith("*");
      return classes * CLASS_WEIGHT + (named ? 1 : 0);
    }
  }

  private final List<CssRule> rules = new ArrayList<>();
  private long matches;

  /**
   * 描き始める前の準備。当てはめた回数を数え直し、規則を優先の低い順（詳細度の低い順、同じなら書いた順）に並べる。
   */
  void prepare() {
    matches = 0;
    rules.sort(Comparator.comparingInt(CssRule::specificity));
  }

  /** CSS の注釈（／＊ … ＊／）を除く。閉じない注釈は最後までを注釈とする。正規表現では、閉じない注釈が多いと時間がかかる。 */
  private static String withoutComments(String text) {
    StringBuilder result = new StringBuilder();
    int position = 0;
    while (position < text.length()) {
      int open = text.indexOf("/*", position);
      if (open < 0) {
        result.append(text, position, text.length());
        break;
      }
      result.append(text, position, open);
      int close = text.indexOf("*/", open + 2);
      position = close < 0 ? text.length() : close + 2;
    }
    return result.toString();
  }

  /** style 要素の中身（CSS）の規則を足す。 */
  void add(String text) {
    String cleaned = withoutComments(text);
    int position = 0;
    while (true) {
      int open = cleaned.indexOf('{', position);
      int close = cleaned.indexOf('}', open + 1);
      if (open < 0 || close < 0) {
        return;
      }
      Map<String, String> declarations = SvgValues.declarations(cleaned.substring(open + 1, close));
      for (String selector : cleaned.substring(position, open).split(",")) {
        if (!selector.isBlank()) {
          rules.add(new CssRule(selector.trim(), declarations));
        }
      }
      position = close + 1;
    }
  }

  /** 要素に当てはまる CSS の宣言（詳細度の高い規則、同じなら後の規則ほど優先）。 */
  Map<String, String> declarationsOf(Element element) {
    Map<String, String> result = new LinkedHashMap<>();
    if (rules.isEmpty()) {
      return result;
    }
    matches += rules.size();
    if (matches > MAX_CSS_MATCHES) {
      throw new IllegalArgumentException("SVG の CSS の規則と要素が多すぎます");
    }
    String tag = SvgElements.tag(element);
    String id = element.getAttribute("id");
    List<String> classes = List.of(element.getAttribute("class").trim().split("\\s+"));
    for (CssRule rule : rules) {
      if (matches(rule.selector(), tag, id, classes)) {
        result.putAll(rule.declarations());
      }
    }
    return result;
  }

  private static boolean matches(String selector, String tag, String id, List<String> classes) {
    if (selector.contains(" ") || selector.contains(">")) {
      return false;
    }
    if (selector.startsWith("#")) {
      return selector.substring(1).equals(id);
    }
    int dot = selector.indexOf('.');
    String tagPart = dot < 0 ? selector : selector.substring(0, dot);
    if (!tagPart.isEmpty() && !tagPart.equals("*") && !tagPart.equals(tag)) {
      return false;
    }
    if (dot < 0) {
      return true;
    }
    for (String name : selector.substring(dot + 1).split("\\.")) {
      if (!classes.contains(name)) {
        return false;
      }
    }
    return true;
  }
}
