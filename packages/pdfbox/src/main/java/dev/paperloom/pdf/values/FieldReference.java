package dev.paperloom.pdf.values;

import java.util.regex.Pattern;

/**
 * 部品の field に書く参照を解釈したもの（帳票定義の形式の参照の文法）。core の values/field-reference.ts と同じ規則。
 * 値を取り出す描画（{@link ValueResolver}）と、参照を確かめる検証が同じ解釈を使う。文法に合わない参照は、
 * 検証では reference.invalid_syntax、描画では値なし（null）になる。
 *
 * <table>
 *   <tr><th>書き方</th><th>意味</th></tr>
 *   <tr><td>項目名</td><td>印字データの values の項目</td></tr>
 *   <tr><td>$page.number・$page.count・$page.isLast</td><td>ページ番号・総ページ数・最後のページか</td></tr>
 *   <tr><td>$page.sum.項目名</td><td>このページの行の合計（頁計）</td></tr>
 *   <tr><td>$page.carriedSum.項目名</td><td>前のページまでの行の合計（繰越）</td></tr>
 *   <tr><td>$list.一覧名.count・$list.一覧名.sum.項目名</td><td>一覧全体の行数・合計</td></tr>
 *   <tr><td>$record.number・$record.count</td><td>何件目か・全件数</td></tr>
 *   <tr><td>$text.名前</td><td>帳票定義の texts の文言</td></tr>
 *   <tr><td>$copy.label・$copy.id・$copy.number・$copy.count</td><td>複写式の部の表示名・名前・何部目か・部数</td></tr>
 * </table>
 *
 * @param kind 参照の種類
 * @param name 項目名・一覧名・文言の名前、$copy の後ろの名前（種類によって使わない）
 * @param field 合計する一覧の項目名（$page.sum・$page.carriedSum・$list.一覧名.sum だけ）
 */
public record FieldReference(Kind kind, String name, String field) {

  /** 参照の種類。 */
  public enum Kind {
    VALUE,
    PAGE_NUMBER,
    PAGE_COUNT,
    PAGE_IS_LAST,
    PAGE_SUM,
    PAGE_CARRIED_SUM,
    LIST_COUNT,
    LIST_SUM,
    RECORD_NUMBER,
    RECORD_COUNT,
    TEXT,
    COPY
  }

  private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z][A-Za-z0-9_]*$");

  /** 参照を解釈する。文法に合わないときは null。 */
  public static FieldReference parse(String reference) {
    if (!reference.startsWith("$")) {
      return isIdentifier(reference) ? new FieldReference(Kind.VALUE, reference, null) : null;
    }
    String[] parts = reference.substring(1).split("\\.", -1);
    return switch (parts[0]) {
      case "page" -> page(parts);
      case "list" -> list(parts);
      case "record" -> record(parts);
      case "text" -> parts.length == 2 && isIdentifier(parts[1]) ? new FieldReference(Kind.TEXT, parts[1], null) : null;
      case "copy" ->
          parts.length == 2 && (parts[1].equals("label") || parts[1].equals("id") || parts[1].equals("number") || parts[1].equals("count"))
              ? new FieldReference(Kind.COPY, parts[1], null)
              : null;
      default -> null;
    };
  }

  /**
   * 固定の文言（表の列の見出しなど）に「$text.名前」と書かれていれば、その名前。それ以外の文言なら null
   * （core の values/resolve-label.ts の textNameOf と同じ）。
   */
  public static String textNameOf(String label) {
    FieldReference reference = parse(label);
    return reference != null && reference.kind() == Kind.TEXT ? reference.name() : null;
  }

  private static FieldReference page(String[] parts) {
    if (parts.length == 2 && parts[1].equals("number")) {
      return new FieldReference(Kind.PAGE_NUMBER, null, null);
    }
    if (parts.length == 2 && parts[1].equals("count")) {
      return new FieldReference(Kind.PAGE_COUNT, null, null);
    }
    if (parts.length == 2 && parts[1].equals("isLast")) {
      return new FieldReference(Kind.PAGE_IS_LAST, null, null);
    }
    if (parts.length != 3 || !isIdentifier(parts[2])) {
      return null;
    }
    return switch (parts[1]) {
      case "sum" -> new FieldReference(Kind.PAGE_SUM, null, parts[2]);
      case "carriedSum" -> new FieldReference(Kind.PAGE_CARRIED_SUM, null, parts[2]);
      default -> null;
    };
  }

  private static FieldReference list(String[] parts) {
    if (parts.length < 3 || !isIdentifier(parts[1])) {
      return null;
    }
    if (parts.length == 3 && parts[2].equals("count")) {
      return new FieldReference(Kind.LIST_COUNT, parts[1], null);
    }
    if (parts.length == 4 && parts[2].equals("sum") && isIdentifier(parts[3])) {
      return new FieldReference(Kind.LIST_SUM, parts[1], parts[3]);
    }
    return null;
  }

  private static FieldReference record(String[] parts) {
    if (parts.length != 2) {
      return null;
    }
    return switch (parts[1]) {
      case "number" -> new FieldReference(Kind.RECORD_NUMBER, null, null);
      case "count" -> new FieldReference(Kind.RECORD_COUNT, null, null);
      default -> null;
    };
  }

  private static boolean isIdentifier(String text) {
    return IDENTIFIER.matcher(text).matches();
  }
}
