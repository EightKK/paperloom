package dev.paperloom.pdf.values;

import dev.paperloom.pdf.json.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 部品を表示する条件（when）と、表の行の書式（rowStyles）の条件を判定する。core の values/evaluate-condition.ts・
 * row-condition.ts・condition-evaluator.ts と同じ規則。
 */
public final class Conditions {

  private Conditions() {}

  /** 部品の when を満たすか。when がなければ常に表示する。 */
  public static boolean isVisible(JsonObject component, RenderScope scope) {
    return !component.has("when") || evaluate(component.object("when"), scope);
  }

  public static boolean evaluate(JsonObject condition, RenderScope scope) {
    return evaluateWith(condition, field -> ValueResolver.resolve(field, scope));
  }

  /** 表の行の書式の条件を、一覧の1行の値で判定する。field は行の項目名として読む。 */
  public static boolean evaluateRow(JsonObject condition, Map<String, Object> row) {
    return evaluateWith(condition, field -> ValueResolver.rowValue(row, field));
  }

  /** 条件を判定する。field の値の取り出し方（帳票の値か、一覧の行か）だけを呼び出し側が決める。 */
  private static boolean evaluateWith(JsonObject condition, Function<String, Object> resolve) {
    if (condition.has("all")) {
      return condition.objects("all").stream().allMatch(child -> evaluateWith(child, resolve));
    }
    if (condition.has("any")) {
      return condition.objects("any").stream().anyMatch(child -> evaluateWith(child, resolve));
    }
    if (condition.has("not")) {
      return !evaluateWith(condition.object("not"), resolve);
    }
    Object value = condition.has("field") ? resolve.apply(condition.string("field")) : null;
    return compare(value, condition);
  }

  private static boolean compare(Object value, JsonObject condition) {
    if (condition.has("isEmpty")) {
      return ScalarValues.isEmpty(value) == condition.bool("isEmpty", true);
    }
    if (condition.asMap().containsKey("equals")) {
      return isSame(value, condition.raw("equals"));
    }
    if (condition.asMap().containsKey("notEquals")) {
      return !isSame(value, condition.raw("notEquals"));
    }
    if (condition.has("in")) {
      return anySame(value, condition.list("in"));
    }
    if (condition.has("notIn")) {
      return !anySame(value, condition.list("notIn"));
    }
    if (condition.has("greaterThan")) {
      return order(value, condition.raw("greaterThan")) > 0;
    }
    if (condition.has("greaterOrEqual")) {
      return order(value, condition.raw("greaterOrEqual")) >= 0;
    }
    if (condition.has("lessThan")) {
      return order(value, condition.raw("lessThan")) < 0;
    }
    if (condition.has("lessOrEqual")) {
      return order(value, condition.raw("lessOrEqual")) <= 0;
    }
    return true;
  }

  private static boolean anySame(Object value, List<Object> candidates) {
    return candidates.stream().anyMatch(candidate -> isSame(value, candidate));
  }

  /** 等しいか。文字として比べる（1 と "1" は等しい）。null は空と等しい。 */
  private static boolean isSame(Object value, Object expected) {
    if (expected == null) {
      return ScalarValues.isEmpty(value);
    }
    return !ScalarValues.isEmpty(value) && ScalarValues.toJsString(value).equals(ScalarValues.toJsString(expected));
  }

  /** 大小。両方が数なら数として、それ以外は文字として比べる。空の値はどの比較も成り立たない（NaN）。 */
  private static double order(Object value, Object expected) {
    if (ScalarValues.isEmpty(value) || value instanceof Boolean) {
      return Double.NaN;
    }
    if (value instanceof Number left && expected instanceof Number right) {
      return left.doubleValue() - right.doubleValue();
    }
    String left = ScalarValues.toJsString(value);
    String right = ScalarValues.toJsString(expected);
    return Integer.signum(compareCodeUnits(left, right));
  }

  /** 文字列の大小（UTF-16 の単位で比べる）。 */
  private static int compareCodeUnits(String left, String right) {
    return left.compareTo(right);
  }
}
