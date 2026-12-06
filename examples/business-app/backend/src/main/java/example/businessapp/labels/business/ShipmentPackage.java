package example.businessapp.labels.business;

import java.util.List;

/**
 * 出荷の箱。1品目だけの箱も、複数の品目を詰め合わせた箱もある。
 *
 * @param sscc GS1 の SSCC（物流用の箱の番号、18桁）
 * @param grossWeightKg 箱を含めた重さ（kg）
 */
public record ShipmentPackage(String packageNo, String sscc, double grossWeightKg, List<PackageLine> lines) {}
