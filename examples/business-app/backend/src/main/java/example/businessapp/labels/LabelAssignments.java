package example.businessapp.labels;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * どの出荷にどのラベルを貼るかのマスタ（ラベルの割り当て）。実際のシステムではデータベースの表にする。
 *
 * <p>条件は得意先・納入先・品目の区分・有効期間。条件に合う行のうち、得意先・納入先・品目の区分を
 * 指定している行ほど優先する（得意先 4、納入先 2、品目の区分 1 の重みの合計が大きい行）。
 * 得意先の "*" はすべての得意先に合う（既定のラベル）。
 */
public final class LabelAssignments {

  /**
   * 割り当ての1行。
   *
   * @param shipTo 納入先コード。null ならすべての納入先
   * @param itemCategory 品目の区分。null ならすべての区分
   * @param version 帳票の版。null なら最も新しい版
   * @param printer 出力先のプリンタの名前（作例では記録するだけ）
   * @param row マスタの何行目か（1から。問題を知らせるときに使う）
   */
  public record Assignment(
      String customer,
      String shipTo,
      String itemCategory,
      String form,
      Integer version,
      LocalDate validFrom,
      LocalDate validTo,
      String printer,
      String note,
      int row) {

    boolean matches(String customerCode, String shipToCode, String category, LocalDate date) {
      return ("*".equals(customer) || customer.equals(customerCode))
          && (shipTo == null || shipTo.equals(shipToCode))
          && (itemCategory == null || itemCategory.equals(category))
          && (validFrom == null || !date.isBefore(validFrom))
          && (validTo == null || !date.isAfter(validTo));
    }

    /** 条件の細かさ。大きいほど優先する。 */
    int specificity() {
      return ("*".equals(customer) ? 0 : 4) + (shipTo == null ? 0 : 2) + (itemCategory == null ? 0 : 1);
    }

    /** 期間を除いた条件が同じか。 */
    boolean sameConditions(Assignment other) {
      return customer.equals(other.customer)
          && java.util.Objects.equals(shipTo, other.shipTo)
          && java.util.Objects.equals(itemCategory, other.itemCategory);
    }

    boolean overlaps(Assignment other) {
      LocalDate start = validFrom == null ? LocalDate.MIN : validFrom;
      LocalDate end = validTo == null ? LocalDate.MAX : validTo;
      LocalDate otherStart = other.validFrom == null ? LocalDate.MIN : other.validFrom;
      LocalDate otherEnd = other.validTo == null ? LocalDate.MAX : other.validTo;
      return !start.isAfter(otherEnd) && !otherStart.isAfter(end);
    }
  }

  private final List<Assignment> rows;
  private final List<String> loadProblems;

  private LabelAssignments(List<Assignment> rows, List<String> loadProblems) {
    this.rows = List.copyOf(rows);
    this.loadProblems = List.copyOf(loadProblems);
  }

  /** 設定ファイル（label-assignments.json）を読む。読めない値は loadProblems に入れ、その行は使わない。 */
  public static LabelAssignments load(Path file) {
    try {
      JsonNode root = new ObjectMapper().readTree(file.toFile());
      List<Assignment> rows = new ArrayList<>();
      List<String> problems = new ArrayList<>();
      int row = 0;
      for (JsonNode node : root.path("assignments")) {
        row++;
        try {
          rows.add(assignment(node, row));
        } catch (IllegalArgumentException error) {
          problems.add(row + "行目：" + error.getMessage());
        }
      }
      return new LabelAssignments(rows, problems);
    } catch (JsonProcessingException error) {
      return new LabelAssignments(List.of(), List.of("JSON として読めません（" + error.getOriginalMessage() + "）"));
    } catch (IOException error) {
      throw new UncheckedIOException("ラベルの割り当てを読めません: " + file, error);
    }
  }

  private static Assignment assignment(JsonNode node, int row) {
    return new Assignment(
        text(node, "customer"),
        text(node, "shipTo"),
        text(node, "itemCategory"),
        text(node, "form"),
        node.hasNonNull("version") ? node.get("version").asInt() : null,
        date(node, "validFrom"),
        date(node, "validTo"),
        text(node, "printer"),
        text(node, "note"),
        row);
  }

  private static LocalDate date(JsonNode node, String key) {
    String text = text(node, key);
    try {
      return text == null ? null : LocalDate.parse(text);
    } catch (DateTimeParseException error) {
      throw new IllegalArgumentException(key + "「" + text + "」を日付（2026-04-01 の形）として読めません", error);
    }
  }

  public List<Assignment> rows() {
    return rows;
  }

  /** 読むときに見つけた問題。1つでもあれば、この割り当ては使わない（{@link LabelSetupCheck}）。 */
  public List<String> loadProblems() {
    return loadProblems;
  }

  /**
   * 出荷の箱に貼るラベルを決める。
   *
   * @throws NoSuchElementException 合う行がないとき
   * @throws IllegalStateException 最も優先する行が2つ以上あるとき
   */
  public Assignment resolve(String customerCode, String shipToCode, String itemCategory, LocalDate date) {
    List<Assignment> matched = rows.stream()
        .filter(row -> row.customer() != null && row.form() != null)
        .filter(row -> row.matches(customerCode, shipToCode, itemCategory, date))
        .toList();
    int best = matched.stream().mapToInt(Assignment::specificity).max().orElse(-1);
    List<Assignment> winners = matched.stream().filter(row -> row.specificity() == best).toList();
    if (winners.isEmpty()) {
      throw new NoSuchElementException(
          "ラベルの割り当てがありません（得意先 " + customerCode + "、納入先 " + shipToCode + "、区分 " + itemCategory + "）");
    }
    if (winners.size() > 1) {
      throw new IllegalStateException("ラベルの割り当てが " + winners.size() + " 行に合います（"
          + winners.stream().map(row -> row.row() + "行目").toList() + "）");
    }
    return winners.get(0);
  }

  private static String text(JsonNode node, String key) {
    return node.hasNonNull(key) ? node.get(key).asText() : null;
  }
}
