package dev.paperloom.pdf.validation.schema;

import java.util.regex.Pattern;

/**
 * JSON Schema の pattern（ECMAScript の正規表現）を、同じ意味の Java の正規表現にする。
 *
 * <p>JSON Schema の pattern は、文字列のどこかに合えばよい（find）。^ と $ で全体を指定するが、ECMAScript の $ は
 * 入力の終わりにだけ合うのに対し、Java の $ は終わりの改行の手前にも合う。そのままでは "#000000\n" や
 * "bg.png\n" のような値が形の検証を通り、描くときに失敗する。そこで、文字クラスの外でエスケープされていない $ を、
 * 入力の終わりにだけ合う \z に置き換える。^ は Java でも（MULTILINE でなければ）入力の始まりにだけ合うのでそのまま使う。
 */
public final class EcmaPatterns {

  private EcmaPatterns() {}

  public static Pattern compile(String ecmaPattern) {
    return Pattern.compile(toJava(ecmaPattern));
  }

  /** 文字クラス（[...]）の外の、エスケープされていない $ を \z にする。 */
  public static String toJava(String ecmaPattern) {
    StringBuilder java = new StringBuilder(ecmaPattern.length() + 4);
    boolean inClass = false;
    for (int index = 0; index < ecmaPattern.length(); index++) {
      char character = ecmaPattern.charAt(index);
      if (character == '\\' && index + 1 < ecmaPattern.length()) {
        java.append(character).append(ecmaPattern.charAt(++index));
        continue;
      }
      if (inClass) {
        inClass = character != ']';
      } else if (character == '[') {
        inClass = true;
      } else if (character == '$') {
        java.append("\\z");
        continue;
      }
      java.append(character);
    }
    return java.toString();
  }
}
