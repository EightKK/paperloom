package example.businessapp.labels.business;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.TreeMap;

/**
 * 作例用の業務データ（メモリーの中）。どのデータを何回読んだかを数え、ラベルを作るときに
 * 実際に読みに行ったデータだけが読まれていることを確かめられるようにする。
 */
public final class SampleBusinessData implements BusinessData {

  /** 自社の GS1 事業者コード（SSCC の先頭に使う）。 */
  private static final String COMPANY_PREFIX = "4569951";

  private final Map<String, Customer> customers = new HashMap<>();
  private final Map<String, ShipTo> shipTos = new HashMap<>();
  private final Map<String, Item> items = new HashMap<>();
  private final Map<String, Lot> lots = new HashMap<>();
  private final Map<String, Shipment> shipments = new LinkedHashMap<>();
  private final Map<String, Integer> reads = new TreeMap<>();
  private int ssccSerial = 1200;

  public SampleBusinessData() {
    customer("A001", "東和自動車工業株式会社", "Towa Motor Industries Co., Ltd.");
    customer("B002", "株式会社みどりマート", "Midori Mart Co., Ltd.");
    customer("C003", "株式会社パシフィック機械", "Pacific Machinery Inc.");
    customer("D004", "北辰商事株式会社", "Hokushin Trading Co., Ltd.");
    customer("E005", "株式会社さくら電機", "Sakura Electric Co., Ltd.");

    shipTo("A001-P1", "A001", "東和自動車工業 第1工場", "愛知県豊田市元町5-1", "P1", "受入3番");
    shipTo("A001-P2", "A001", "東和自動車工業 第2工場", "愛知県みよし市三好町2-8", "P2", "B棟 受入1");
    shipTo("B002-DC", "B002", "みどりマート 東日本物流センター", "埼玉県加須市大室600", "DC1", "3番バース");
    shipTo("C003-LB", "C003", "Pacific Machinery Inc. Long Beach Warehouse",
        "1200 Harbor Blvd, Long Beach, CA 90813, USA", "LB", "Dock 7");
    shipTo("D004-HQ", "D004", "北辰商事 本社倉庫", "東京都江東区新木場2-3-10", "HQ", "1階 入荷場");
    shipTo("E005-KS", "E005", "さくら電機 草津工場", "滋賀県草津市野路町1500", "KS", "第2受入");

    item("BRK-AL-2041", "ブラケット（アルミ A5052）", "Bracket, Aluminum A5052", "PARTS", null, null, "JP", 0.085,
        Map.of("A001", "85310-TW204", "C003", "PM-77012", "E005", "SK-2041-B"));
    item("HSG-PB-1180", "ハウジング（PBT 黒）", "Housing, PBT Black", "PARTS", null, null, "JP", 0.042,
        Map.of("A001", "85320-TW118", "D004", "HK-1180"));
    item("SCR-M4-12", "なべ小ねじ M4×12", "Pan Head Screw M4x12", "PARTS", null, null, "JP", 0.002,
        Map.of("D004", "HK-M412"));
    item("SPR-C-08", "圧縮コイルばね φ8", "Compression Spring 8mm", "PARTS", null, null, "JP", 0.004,
        Map.of("D004", "HK-SPRC8"));
    item("GSK-NB-30", "ガスケット（NBR）φ30", "Gasket, NBR 30mm", "PARTS", null, null, "VN", 0.006,
        Map.of("D004", "HK-GSK30"));
    item("FD-GRN-500", "有機グラノーラ 500g", "Organic Granola 500g", "FOOD", withCheckDigit("491234567890"),
        withCheckDigit("1491234567890"), "JP", 0.52, Map.of("B002", "M-50021"));
    item("HH-SPG-03", "キッチンスポンジ 3個入", "Kitchen Sponge 3pcs", "GENERAL", withCheckDigit("491234511111"),
        withCheckDigit("1491234511111"), "CN", 0.04, Map.of("B002", "M-71003"));

    lot("L2612A", "BRK-AL-2041", "2026-12-01", null);
    lot("L2612B", "HSG-PB-1180", "2026-12-02", null);
    lot("L2611S", "SCR-M4-12", "2026-11-20", null);
    lot("L2611K", "SPR-C-08", "2026-11-18", null);
    lot("L2610G", "GSK-NB-30", "2026-10-30", null);
    lot("G261128", "FD-GRN-500", "2026-11-28", "2027-05-31");
    lot("S261115", "HH-SPG-03", "2026-11-15", null);

    shipment("S-26120501", "A001", "A001-P1", "SO-10021", "TW-PO-558120", "2026-12-05", "2026-12-08",
        single("BRK-AL-2041", "L2612A", 100, 9.4),
        single("BRK-AL-2041", "L2612A", 100, 9.4),
        single("BRK-AL-2041", "L2612A", 60, 5.7));
    shipment("S-26120502", "A001", "A001-P2", "SO-10022", "TW-PO-558197", "2026-12-05", "2026-12-07",
        single("HSG-PB-1180", "L2612B", 200, 9.0),
        single("HSG-PB-1180", "L2612B", 200, 9.0));
    shipment("S-26120503", "B002", "B002-DC", "SO-10023", "MM-2612-0088", "2026-12-05", "2026-12-06",
        single("FD-GRN-500", "G261128", 12, 6.6),
        single("FD-GRN-500", "G261128", 12, 6.6),
        single("HH-SPG-03", "S261115", 48, 2.3));
    shipment("S-26120504", "C003", "C003-LB", "SO-10024", "PMI-PO-24-0917", "2026-12-05", "2027-01-10",
        single("BRK-AL-2041", "L2612A", 200, 18.2),
        single("BRK-AL-2041", "L2612A", 150, 13.9));
    shipment("S-26120505", "D004", "D004-HQ", "SO-10025", "HKS-77310", "2026-12-05", "2026-12-07",
        mixed(4.8, new PackageLine("HSG-PB-1180", "L2612B", 40), new PackageLine("SCR-M4-12", "L2611S", 500),
            new PackageLine("SPR-C-08", "L2611K", 200)),
        mixed(6.1, new PackageLine("HSG-PB-1180", "L2612B", 60), new PackageLine("SCR-M4-12", "L2611S", 1000),
            new PackageLine("SPR-C-08", "L2611K", 300), new PackageLine("GSK-NB-30", "L2610G", 120),
            new PackageLine("BRK-AL-2041", "L2612A", 20), new PackageLine("SCR-M4-12", "L2611S", 200),
            new PackageLine("GSK-NB-30", "L2610G", 80), new PackageLine("SPR-C-08", "L2611K", 100)));
    shipment("S-26120506", "E005", "E005-KS", "SO-10026", "SKR-120588", "2026-12-05", "2026-12-09",
        single("BRK-AL-2041", "L2612A", 50, 4.6),
        single("BRK-AL-2041", "L2612A", 50, 4.6));
  }

  @Override
  public Shipment shipment(String shipmentNo) {
    return find(shipments, shipmentNo, "出荷");
  }

  @Override
  public Customer customer(String code) {
    return find(customers, code, "得意先");
  }

  @Override
  public ShipTo shipTo(String code) {
    return find(shipTos, code, "納入先");
  }

  @Override
  public Item item(String code) {
    return find(items, code, "品目");
  }

  @Override
  public Lot lot(String lotNo) {
    return find(lots, lotNo, "ロット");
  }

  /** 出荷の番号の一覧（作例で使う）。 */
  public List<String> shipmentNumbers() {
    return new ArrayList<>(shipments.keySet());
  }

  /** データの種類ごとの読んだ回数を返し、数え直す。 */
  public Map<String, Integer> takeReadCounts() {
    Map<String, Integer> counts = new TreeMap<>(reads);
    reads.clear();
    return counts;
  }

  private <T> T find(Map<String, T> table, String key, String kind) {
    reads.merge(kind, 1, Integer::sum);
    T value = table.get(key);
    if (value == null) {
      throw new NoSuchElementException(kind + "「" + key + "」がありません");
    }
    return value;
  }

  private void customer(String code, String name, String nameEn) {
    customers.put(code, new Customer(code, name, nameEn));
  }

  private void shipTo(String code, String customer, String name, String address, String plant, String dock) {
    shipTos.put(code, new ShipTo(code, customer, name, address, plant, dock));
  }

  private void item(
      String code, String name, String nameEn, String category, String jan, String gtin14, String origin,
      double weight, Map<String, String> customerPartNumbers) {
    items.put(code, new Item(code, name, nameEn, category, jan, gtin14, origin, weight, customerPartNumbers));
  }

  private void lot(String lotNo, String itemCode, String manufacturedOn, String expiresOn) {
    lots.put(lotNo, new Lot(lotNo, itemCode, LocalDate.parse(manufacturedOn),
        expiresOn == null ? null : LocalDate.parse(expiresOn)));
  }

  private void shipment(
      String no, String customer, String shipTo, String orderNo, String customerOrderNo, String shippedOn,
      String deliveryDate, ShipmentPackage... packages) {
    List<ShipmentPackage> numbered = new ArrayList<>();
    for (int index = 0; index < packages.length; index++) {
      ShipmentPackage draft = packages[index];
      numbered.add(new ShipmentPackage(
          no + "-" + String.format("%02d", index + 1), draft.sscc(), draft.grossWeightKg(), draft.lines()));
    }
    shipments.put(no, new Shipment(no, customer, shipTo, orderNo, customerOrderNo, LocalDate.parse(shippedOn),
        LocalDate.parse(deliveryDate), List.copyOf(numbered)));
  }

  private ShipmentPackage single(String itemCode, String lotNo, int quantity, double grossWeightKg) {
    return mixed(grossWeightKg, new PackageLine(itemCode, lotNo, quantity));
  }

  private ShipmentPackage mixed(double grossWeightKg, PackageLine... lines) {
    String sscc = withCheckDigit("0" + COMPANY_PREFIX + String.format("%09d", ssccSerial++));
    return new ShipmentPackage("", sscc, grossWeightKg, List.of(lines));
  }

  /** GS1 のチェックデジット（JAN・GTIN・SSCC に共通）を末尾に足す。 */
  static String withCheckDigit(String digits) {
    int sum = 0;
    for (int index = 0; index < digits.length(); index++) {
      int digit = digits.charAt(digits.length() - 1 - index) - '0';
      sum += index % 2 == 0 ? digit * 3 : digit;
    }
    return digits + (10 - sum % 10) % 10;
  }
}
