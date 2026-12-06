package example.businessapp.labels;

import example.businessapp.labels.business.Item;
import example.businessapp.labels.business.Lot;
import example.businessapp.labels.business.PackageLine;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * ラベルに使えるデータ項目の一覧（データ項目のカタログ）。ラベルに載りそうな項目を、得意先に関係なく
 * ここに1度だけ用意しておく。帳票定義は inputs にこの名前を書くだけで、その項目を使える。
 *
 * <p>得意先ごとの違いは帳票定義（JSON）と割り当てのマスタにだけ書き、このクラスには書かない。
 * どの得意先も使っていない項目があってもかまわない（使われるまでデータは読まない）。
 */
public final class DataItemCatalog {

  /** 値の項目。extractor は値がないとき null を返す。 */
  public record ValueItem(String key, DataType type, String description, Function<LabelContext, Object> extractor) {}

  /** 一覧の1行を作る材料。 */
  public record Row(LabelContext context, PackageLine line, int lineNo) {}

  /** 一覧の列。 */
  public record ListField(String key, DataType type, String description, Function<Row, Object> extractor) {}

  /** 一覧の項目（箱の中身の明細など）。 */
  public record ListItem(
      String key, String description, Function<LabelContext, List<Row>> rows, Map<String, ListField> fields) {}

  private final Map<String, ValueItem> values = new LinkedHashMap<>();
  private final Map<String, ListItem> lists = new LinkedHashMap<>();

  public Map<String, ValueItem> values() {
    return Collections.unmodifiableMap(values);
  }

  public Map<String, ListItem> lists() {
    return Collections.unmodifiableMap(lists);
  }

  /** 値の項目を足す。 */
  public DataItemCatalog value(String key, DataType type, String description, Function<LabelContext, Object> extractor) {
    if (values.containsKey(key)) {
      throw new IllegalArgumentException("データ項目「" + key + "」が重複しています");
    }
    values.put(key, new ValueItem(key, type, description, extractor));
    return this;
  }

  /** 一覧の項目を足す。 */
  public DataItemCatalog list(
      String key, String description, Function<LabelContext, List<Row>> rows, ListField... fields) {
    Map<String, ListField> byKey = new LinkedHashMap<>();
    for (ListField field : fields) {
      byKey.put(field.key(), field);
    }
    lists.put(key, new ListItem(key, description, rows, Collections.unmodifiableMap(byKey)));
    return this;
  }

  /**
   * この会社のラベルで使いそうなデータ項目。得意先が増えても、ここは変えない。
   * 既存の項目から作れる値（バーコードの中身など）は、ここではなく派生項目（derived-items.json）に書く。
   */
  public static DataItemCatalog standard() {
    DataItemCatalog catalog = new DataItemCatalog();
    // 出荷・受注
    catalog
        .value("shipmentNo", DataType.STRING, "出荷番号", c -> c.shipment().shipmentNo())
        .value("orderNo", DataType.STRING, "受注番号（自社）", c -> c.shipment().orderNo())
        .value("customerOrderNo", DataType.STRING, "得意先の注文番号", c -> c.shipment().customerOrderNo())
        .value("shippedOn", DataType.DATE, "出荷日", c -> c.shipment().shippedOn())
        .value("deliveryDate", DataType.DATE, "納入日", c -> c.shipment().deliveryDate());
    // 得意先・納入先
    catalog
        .value("customerCode", DataType.STRING, "得意先コード", c -> c.shipment().customerCode())
        .value("customerName", DataType.STRING, "得意先名", c -> c.customer().name())
        .value("customerNameEn", DataType.STRING, "得意先名（英語）", c -> c.customer().nameEn())
        .value("shipToName", DataType.STRING, "納入先名", c -> c.shipTo().name())
        .value("shipToAddress", DataType.STRING, "納入先の住所", c -> c.shipTo().address())
        .value("plantCode", DataType.STRING, "得意先の工場コード", c -> c.shipTo().plantCode())
        .value("deliveryDock", DataType.STRING, "受入場所", c -> c.shipTo().dock());
    // 箱
    catalog
        .value("packageNo", DataType.STRING, "箱番号", c -> c.shipmentPackage().packageNo())
        .value("packageNumber", DataType.NUMBER, "出荷の中で何箱目か", LabelContext::packageNumber)
        .value("packageCount", DataType.NUMBER, "出荷の箱の数", LabelContext::packageCount)
        .value("sscc", DataType.STRING, "SSCC（物流用の箱の番号、18桁）", c -> c.shipmentPackage().sscc())
        .value("grossWeightKg", DataType.NUMBER, "総重量（kg）", c -> c.shipmentPackage().grossWeightKg())
        .value("netWeightKg", DataType.NUMBER, "正味重量（kg）。品目の重さ×数量の合計", DataItemCatalog::netWeight)
        .value("lineCount", DataType.NUMBER, "箱の中の品目の行数", c -> c.shipmentPackage().lines().size())
        .value("quantity", DataType.NUMBER, "箱の中の数量の合計",
            c -> c.shipmentPackage().lines().stream().mapToInt(PackageLine::quantity).sum());
    // 品目（箱の先頭の行の品目）
    catalog
        .value("itemCode", DataType.STRING, "自社品番", c -> c.mainItem().code())
        .value("itemName", DataType.STRING, "品名", c -> c.mainItem().name())
        .value("itemNameEn", DataType.STRING, "品名（英語）", c -> c.mainItem().nameEn())
        .value("itemCategory", DataType.STRING, "品目の区分", c -> c.mainItem().category())
        .value("customerPartNo", DataType.STRING, "得意先品番",
            c -> c.mainItem().customerPartNumbers().get(c.shipment().customerCode()))
        .value("janCode", DataType.STRING, "JAN コード（13桁）", c -> c.mainItem().janCode())
        .value("gtin14", DataType.STRING, "集合包装用の GTIN（14桁）", c -> c.mainItem().gtin14())
        .value("countryOfOrigin", DataType.STRING, "原産国（ISO の2文字）", c -> c.mainItem().countryOfOrigin());
    // ロット（箱の先頭の行のロット）
    catalog
        .value("lotNo", DataType.STRING, "ロット番号", c -> c.mainLine().lotNo())
        .value("manufacturedOn", DataType.DATE, "製造日", c -> c.mainLot().manufacturedOn())
        .value("expiresOn", DataType.DATE, "賞味期限・使用期限", c -> c.mainLot().expiresOn());
    // 箱の中身の明細
    catalog.list(
        "contents",
        "箱の中身（1行が1品目・1ロット）",
        DataItemCatalog::contentRows,
        new ListField("lineNo", DataType.NUMBER, "行番号", Row::lineNo),
        new ListField("itemCode", DataType.STRING, "自社品番", r -> item(r).code()),
        new ListField("itemName", DataType.STRING, "品名", r -> item(r).name()),
        new ListField("itemNameEn", DataType.STRING, "品名（英語）", r -> item(r).nameEn()),
        new ListField("customerPartNo", DataType.STRING, "得意先品番",
            r -> item(r).customerPartNumbers().get(r.context().shipment().customerCode())),
        new ListField("lotNo", DataType.STRING, "ロット番号", r -> r.line().lotNo()),
        new ListField("expiresOn", DataType.DATE, "期限", r -> lot(r).expiresOn()),
        new ListField("quantity", DataType.NUMBER, "数量", r -> r.line().quantity()));
    return catalog;
  }

  private static double netWeight(LabelContext context) {
    double total = 0;
    for (PackageLine line : context.shipmentPackage().lines()) {
      total += context.item(line.itemCode()).unitWeightKg() * line.quantity();
    }
    return Math.round(total * 100) / 100.0;
  }

  private static List<Row> contentRows(LabelContext context) {
    List<Row> rows = new ArrayList<>();
    List<PackageLine> lines = context.shipmentPackage().lines();
    for (int index = 0; index < lines.size(); index++) {
      rows.add(new Row(context, lines.get(index), index + 1));
    }
    return rows;
  }

  private static Item item(Row row) {
    return row.context().item(row.line().itemCode());
  }

  private static Lot lot(Row row) {
    return row.context().lot(row.line().lotNo());
  }
}
