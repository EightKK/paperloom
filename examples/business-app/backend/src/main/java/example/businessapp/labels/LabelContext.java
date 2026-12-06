package example.businessapp.labels;

import example.businessapp.labels.business.BusinessData;
import example.businessapp.labels.business.Customer;
import example.businessapp.labels.business.Item;
import example.businessapp.labels.business.Lot;
import example.businessapp.labels.business.PackageLine;
import example.businessapp.labels.business.Shipment;
import example.businessapp.labels.business.ShipmentPackage;
import example.businessapp.labels.business.ShipTo;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ラベル1枚（出荷の箱1つ）を作るときの材料。得意先・納入先・品目・ロットは、データ項目が初めて求めたときに
 * 読み、同じ出荷の中で使い回す。帳票定義が使わない項目のデータは読みに行かない。
 */
public final class LabelContext {

  /** 1つの出荷の中で読んだデータを使い回すための入れ物。 */
  public static final class ShipmentScope {

    private final BusinessData data;
    private final Shipment shipment;
    private Customer customer;
    private ShipTo shipTo;
    private final Map<String, Item> items = new HashMap<>();
    private final Map<String, Lot> lots = new HashMap<>();

    public ShipmentScope(BusinessData data, Shipment shipment) {
      this.data = data;
      this.shipment = shipment;
    }

    /** 出荷の箱ごとの材料。 */
    public List<LabelContext> packages() {
      List<ShipmentPackage> packages = shipment.packages();
      return java.util.stream.IntStream.range(0, packages.size())
          .mapToObj(index -> new LabelContext(this, packages.get(index), index + 1, packages.size()))
          .toList();
    }
  }

  private final ShipmentScope scope;
  private final ShipmentPackage shipmentPackage;
  private final int packageNumber;
  private final int packageCount;

  private LabelContext(ShipmentScope scope, ShipmentPackage shipmentPackage, int packageNumber, int packageCount) {
    this.scope = scope;
    this.shipmentPackage = shipmentPackage;
    this.packageNumber = packageNumber;
    this.packageCount = packageCount;
  }

  public Shipment shipment() {
    return scope.shipment;
  }

  public ShipmentPackage shipmentPackage() {
    return shipmentPackage;
  }

  /** 出荷の中で何箱目か（1から）。 */
  public int packageNumber() {
    return packageNumber;
  }

  public int packageCount() {
    return packageCount;
  }

  public Customer customer() {
    if (scope.customer == null) {
      scope.customer = scope.data.customer(scope.shipment.customerCode());
    }
    return scope.customer;
  }

  public ShipTo shipTo() {
    if (scope.shipTo == null) {
      scope.shipTo = scope.data.shipTo(scope.shipment.shipToCode());
    }
    return scope.shipTo;
  }

  public Item item(String code) {
    return scope.items.computeIfAbsent(code, scope.data::item);
  }

  public Lot lot(String lotNo) {
    return scope.lots.computeIfAbsent(lotNo, scope.data::lot);
  }

  /** 箱の先頭の行（1品目だけの箱なら、その品目）。 */
  public PackageLine mainLine() {
    return shipmentPackage.lines().get(0);
  }

  public Item mainItem() {
    return item(mainLine().itemCode());
  }

  public Lot mainLot() {
    return lot(mainLine().lotNo());
  }
}
