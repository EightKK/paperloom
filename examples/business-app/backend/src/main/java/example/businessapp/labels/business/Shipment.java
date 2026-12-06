package example.businessapp.labels.business;

import java.time.LocalDate;
import java.util.List;

/**
 * 出荷（既存の業務システムの出荷指示）。1つの出荷は複数の箱（ShipmentPackage）からなり、箱ごとにラベルを1枚貼る。
 *
 * @param customerOrderNo 得意先の注文番号
 */
public record Shipment(
    String shipmentNo,
    String customerCode,
    String shipToCode,
    String orderNo,
    String customerOrderNo,
    LocalDate shippedOn,
    LocalDate deliveryDate,
    List<ShipmentPackage> packages) {}
