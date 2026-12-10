package dev.paperloom.pdf.generated;

// npm run generate-types が、帳票定義「納品書」（deliveryNote 第1版）の inputs から作った型。手で直さない。

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「納品書」の印字データ（1件）。toFormData() で Paperloom に渡す形にする。
 *
 * @param values 1枚に1つずつある項目
 * @param lines 出荷明細（null は行なし）
 */
public record DeliveryNoteData(Values values, List<LinesRow> lines) {

  /**
   * 1枚に1つずつある項目。
   *
   * @param customerName 納品先・必須
   * @param companyName 発行元・必須
   * @param department 部署
   * @param companyLocation 拠点
   * @param deliveryNo 納品番号・必須
   * @param deliveryDate 納品日・必須・YYYY-MM-DD
   * @param shippingSite 出荷拠点
   * @param note 備考
   */
  public record Values(String customerName, String companyName, String department, String companyLocation, String deliveryNo, LocalDate deliveryDate, String shippingSite, String note) {}

  /**
   * 出荷明細の1行。
   *
   * @param line 行
   * @param itemCode 品目コード・必須
   * @param itemName 品名
   * @param lotNumber 製造ロット
   * @param quantity 数量・必須
   * @param unit 単位
   */
  public record LinesRow(Number line, String itemCode, String itemName, String lotNumber, Number quantity, String unit) {}

  /** Paperloom の描画・検証に渡す形にする。null の項目は入れず、日付は YYYY-MM-DD、日時と時刻は秒までの文字列にする。 */
  public dev.paperloom.pdf.definition.FormData toFormData() {
    Map<String, Object> valueMap = new LinkedHashMap<>();
    put(valueMap, "customerName", values.customerName());
    put(valueMap, "companyName", values.companyName());
    put(valueMap, "department", values.department());
    put(valueMap, "companyLocation", values.companyLocation());
    put(valueMap, "deliveryNo", values.deliveryNo());
    put(valueMap, "deliveryDate", values.deliveryDate());
    put(valueMap, "shippingSite", values.shippingSite());
    put(valueMap, "note", values.note());
    Map<String, List<Map<String, Object>>> listMap = new LinkedHashMap<>();
    listMap.put("lines", this.lines == null ? java.util.List.of() : this.lines.stream().map(DeliveryNoteData::linesRowMap).toList());
    return new dev.paperloom.pdf.definition.FormData(valueMap, listMap);
  }

  private static Map<String, Object> linesRowMap(LinesRow row) {
    Map<String, Object> map = new LinkedHashMap<>();
    put(map, "line", row.line());
    put(map, "itemCode", row.itemCode());
    put(map, "itemName", row.itemName());
    put(map, "lotNumber", row.lotNumber());
    put(map, "quantity", row.quantity());
    put(map, "unit", row.unit());
    return map;
  }

  private static void put(Map<String, Object> map, String key, Object value) {
    if (value instanceof LocalDate date) {
      map.put(key, date.toString());
    } else if (value instanceof LocalDateTime dateTime) {
      map.put(key, dateTime.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString());
    } else if (value instanceof LocalTime time) {
      map.put(key, time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString());
    } else if (value != null) {
      map.put(key, value);
    }
  }
}
