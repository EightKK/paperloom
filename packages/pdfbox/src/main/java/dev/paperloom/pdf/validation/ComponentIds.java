package dev.paperloom.pdf.validation;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 検証結果や描画の問題に、問題のある部品の id を添える（core の validation/component-ids.ts と同じ規則）。
 * 場所（path）は並び順の番号なので、手前に部品を足すと変わる。id のある部品は、版が変わっても同じ名前で追えるようにする。
 * 部品に id がなければ何も添えない。親の部品の id で代えると、直す部品を取り違えるため。
 */
public final class ComponentIds {

  /** 場所のうち、いちばん内側の部品を指す先頭の部分（/body と /children/番号 の繰り返し）。 */
  private static final Pattern COMPONENT_PATH = Pattern.compile("^/body(?:/children/[0-9]+)*(?=/|$)");

  /** 部品の id の形（core の IDENTIFIER_PATTERN と同じ）。 */
  private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z][A-Za-z0-9_]*");

  private ComponentIds() {}

  /** @param definition JSON を読み込んだままの帳票定義。形の検証に通っていない値も渡せる */
  public static List<Issue> addTo(List<Issue> issues, Object definition) {
    return issues.stream().map(issue -> addTo(issue, definition)).toList();
  }

  /** 部品の id が分かれば添えた問題を、分からなければ元の問題を返す。 */
  public static Issue addTo(Issue issue, Object definition) {
    Matcher matcher = COMPONENT_PATH.matcher(issue.path());
    if (!matcher.find() || !(valueAt(definition, matcher.group()) instanceof Map<?, ?> component)) {
      return issue;
    }
    // 形の誤った id は、改行などを含むことがあり、部品を指す名前として使えない。
    return component.get("id") instanceof String id && IDENTIFIER.matcher(id).matches()
        ? new Issue(issue.severity(), issue.code(), issue.path(), issue.message(), id)
        : issue;
  }

  private static Object valueAt(Object definition, String componentPath) {
    Object value = definition;
    for (String segment : componentPath.substring(1).split("/")) {
      if (value instanceof List<?> list) {
        int index = Integer.parseInt(segment);
        value = index < list.size() ? list.get(index) : null;
      } else {
        value = value instanceof Map<?, ?> map ? map.get(segment) : null;
      }
    }
    return value;
  }
}
