package example.businessapp.labels.business;

import java.util.Map;

/**
 * 品目（自社の品目マスタ）。
 *
 * @param code 自社品番
 * @param category 品目の区分（FOOD・GENERAL・PARTS など）
 * @param janCode JAN コード（13桁。販売用の品目だけ）
 * @param gtin14 集合包装用の GTIN（14桁。ケースで出す品目だけ）
 * @param unitWeightKg 1個の重さ（kg）
 * @param customerPartNumbers 得意先ごとの品番（得意先コード → 得意先品番）
 */
public record Item(
    String code,
    String name,
    String nameEn,
    String category,
    String janCode,
    String gtin14,
    String countryOfOrigin,
    double unitWeightKg,
    Map<String, String> customerPartNumbers) {}
