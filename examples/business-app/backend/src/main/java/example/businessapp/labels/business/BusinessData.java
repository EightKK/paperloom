package example.businessapp.labels.business;

/**
 * 既存の業務システムのデータを読む窓口。実際のシステムではデータベースや API を読む実装にする。
 * 見つからないときは例外にする。
 */
public interface BusinessData {

  Shipment shipment(String shipmentNo);

  Customer customer(String code);

  ShipTo shipTo(String code);

  Item item(String code);

  Lot lot(String lotNo);
}
