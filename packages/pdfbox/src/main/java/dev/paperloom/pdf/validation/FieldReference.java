package dev.paperloom.pdf.validation;

import java.util.regex.Pattern;

/**
 * 部品の field に書く参照を解釈したもの（帳票定義の形式の参照の文法）。
 *
 * @param kind 参照の種類
 * @param name 項目名・一覧名・文言の名前（種類によって使わない）
 * @param field 一覧の項目名（合計の参照だけ）
 */
record FieldReference(Kind kind, String name, String field) {

  enum Kind {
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
  static FieldReference parse(String reference) {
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

  static boolean isIdentifier(String text) {
    return IDENTIFIER.matcher(text).matches();
  }
}
