package example.businessapp.labels.business;

/**
 * 納入先（得意先の工場・物流センターなど）。
 *
 * @param plantCode 得意先が自分の工場を表すコード
 * @param dock 受入場所（荷受けの場所）
 */
public record ShipTo(String code, String customerCode, String name, String address, String plantCode, String dock) {}
