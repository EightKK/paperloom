package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import java.util.ArrayList;
import java.util.List;

/**
 * heightMm を書いた stack・row の子が、その高さからはみ出していないかを確かめる
 * （core の validation/rules/flex-height-rule.ts と同じ規則・同じ順・同じ文）。
 *
 * <ul>
 *   <li>stack：子の高さと間（gapMm）の合計を比べる。子の高さがすべて帳票定義で決まるときだけ比べる。表示の条件（when）の
 *       ある子は、描かないことがあるので数えない
 *   <li>row：子を1つずつ row の高さと比べる。when のある子も比べる
 * </ul>
 */
public final class FlexHeightRule {

  private FlexHeightRule() {}

  public static List<Issue> check(List<ComponentVisit> visits) {
    List<Issue> issues = new ArrayList<>();
    for (ComponentVisit visit : visits) {
      JsonObject component = visit.component();
      if (!component.has("heightMm")) {
        continue;
      }
      if ("stack".equals(visit.type())) {
        issues.addAll(stack(component, visit.path()));
      } else if ("row".equals(visit.type())) {
        issues.addAll(row(component, visit.path()));
      }
    }
    return issues;
  }

  private static List<Issue> stack(JsonObject stack, String path) {
    double height = stack.number("heightMm");
    double total = 0;
    int shown = 0;
    for (JsonObject child : stack.objects("children")) {
      if (child.has("when")) {
        continue;
      }
      Double childHeight = knownHeight(child);
      if (childHeight == null) {
        return List.of();
      }
      total += childHeight;
      shown++;
    }
    total += stack.number("gapMm", Defaults.GAP_MM) * Math.max(shown - 1, 0);
    if (total <= height + MmTolerance.TOLERANCE_MM) {
      return List.of();
    }
    return List.of(
        Issue.error(
            "layout.out_of_bounds",
            path,
            "stack からはみ出しています。子の高さと間（gapMm）の合計 "
                + MmTolerance.round(total)
                + "mm が stack の高さ "
                + MmTolerance.round(height)
                + "mm を超えています"));
  }

  private static List<Issue> row(JsonObject row, String path) {
    double height = row.number("heightMm");
    List<String> taller = new ArrayList<>();
    List<JsonObject> children = row.objects("children");
    for (int index = 0; index < children.size(); index++) {
      Double childHeight = knownHeight(children.get(index));
      if (childHeight != null && childHeight > height + MmTolerance.TOLERANCE_MM) {
        taller.add("children/" + index + " は " + MmTolerance.round(childHeight) + "mm");
      }
    }
    if (taller.isEmpty()) {
      return List.of();
    }
    return List.of(
        Issue.error(
            "layout.out_of_bounds",
            path,
            "row からはみ出しています。子の高さが row の高さ " + MmTolerance.round(height) + "mm を超えています（" + String.join("・", taller) + "）"));
  }

  /** 帳票定義だけで決まる部品の高さ（mm）。heightMm を書いた部品はその値、rule は線の太さ。ほかは null。 */
  private static Double knownHeight(JsonObject component) {
    if ("rule".equals(component.string("type"))) {
      return component.number("thicknessMm", Defaults.LINE_MM);
    }
    return component.numberOrNull("heightMm");
  }
}
