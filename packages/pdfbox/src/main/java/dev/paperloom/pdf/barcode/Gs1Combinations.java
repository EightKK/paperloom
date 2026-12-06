package dev.paperloom.pdf.barcode;

import dev.paperloom.pdf.barcode.Gs1Syntax.Rule;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * GS1 の AI の組み合わせの検査。BWIPP の gs1process と同じく、次を確かめる。
 *
 * <ul>
 *   <li>同じ AI を繰り返すときは、データも同じであること
 *   <li>一緒に使えない AI（表の ex）がないこと
 *   <li>必要な AI（表の req）がそろっていること。BWIPP は GS1 DataMatrix でだけ確かめ、GS1-128 では確かめない
 *       （gs1-128 の lintreqs の既定が false）ので、呼び出し側が選ぶ
 * </ul>
 */
final class Gs1Combinations {

  /** 4桁の AI の型の末尾の文字。任意の数字を表す（310n は 3100〜3109、31nn は 3100〜3199）。 */
  private static final char ANY_DIGIT = 'n';

  private Gs1Combinations() {}

  static void check(List<Gs1.Element> elements, boolean checkRequisites, Gs1Syntax syntax) {
    Map<String, String> values = valuesWithoutConflicts(elements);
    List<String> ais = elements.stream().map(Gs1.Element::ai).toList();
    for (String ai : ais) {
      Rule rule = syntax.rule(ai).orElseThrow();
      for (String pattern : rule.exclusive()) {
        if (exists(pattern, ai, ais, values)) {
          throw new BarcodeException("AI (" + ai + ") と AI (" + pattern + ") は一緒に使えません" + wildcardNote(pattern));
        }
      }
      if (checkRequisites) {
        rule.requisites().forEach(alternatives -> requireOneOf(alternatives, ai, ais, values));
      }
    }
  }

  /** AI ごとのデータ。同じ AI が違うデータで繰り返されていれば例外にする。 */
  private static Map<String, String> valuesWithoutConflicts(List<Gs1.Element> elements) {
    Map<String, String> values = new HashMap<>();
    for (Gs1.Element element : elements) {
      String previous = values.putIfAbsent(element.ai(), element.data());
      if (previous != null && !previous.equals(element.data())) {
        throw new BarcodeException("AI (" + element.ai() + ") が2回あり、データが違います。同じ AI は同じデータにしてください");
      }
    }
    return values;
  }

  /** 候補のどれか1つの AI がすべてそろっていること。 */
  private static void requireOneOf(List<List<String>> alternatives, String ai, List<String> ais, Map<String, String> values) {
    boolean isSatisfied = alternatives.stream()
        .anyMatch(sequence -> sequence.stream().allMatch(pattern -> exists(pattern, ai, ais, values)));
    if (isSatisfied) {
      return;
    }
    String candidates = alternatives.stream()
        .map(sequence -> sequence.stream().map(pattern -> "(" + pattern + ")").collect(Collectors.joining("と")))
        .collect(Collectors.joining("・"));
    String which = alternatives.size() > 1 ? "のどれか" : "";
    throw new BarcodeException("AI (" + ai + ") を使うときは、AI " + candidates + which + "も書いてください"
        + wildcardNote(candidates));
  }

  /**
   * pattern に合う AI が、self のほかにあるか。BWIPP の aiexists と同じく、そのままの AI があればよく、
   * 4桁で末尾が n の型なら、self 以外の4桁の AI が先頭（nn なら2桁、n なら3桁）で合えばよい。
   */
  private static boolean exists(String pattern, String self, List<String> ais, Map<String, String> values) {
    if (values.containsKey(pattern)) {
      return true;
    }
    if (pattern.length() != 4 || pattern.charAt(3) != ANY_DIGIT) {
      return false;
    }
    String prefix = pattern.substring(0, pattern.charAt(2) == ANY_DIGIT ? 2 : 3);
    return ais.stream().anyMatch(ai -> !ai.equals(self) && ai.length() == 4 && ai.startsWith(prefix));
  }

  private static String wildcardNote(String text) {
    return text.indexOf(ANY_DIGIT) >= 0 ? "（n は任意の数字）" : "";
  }
}
