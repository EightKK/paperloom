package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;

/**
 * 帳票定義から寸法を計算する。core の definition/geometry.ts と同じ計算のうち、検証で使うもの
 * （ラベル用紙の面の位置と並びの範囲は pagination の LabelGrid）。長さはすべて mm。
 */
final class Geometry {

  private Geometry() {}

  /** 用紙から余白を除いた、描ける領域の大きさ [幅, 高さ]。 */
  static double[] contentArea(JsonObject definition) {
    JsonObject paper = definition.object("paper");
    double margin = paper.number("marginMm");
    return new double[] {paper.number("widthMm") - margin * 2, paper.number("heightMm") - margin * 2};
  }

  /** 描ける領域があるか（余白が用紙の幅・高さの半分より小さいか）。 */
  static boolean hasDrawableArea(JsonObject definition) {
    double[] area = contentArea(definition);
    return area[0] > 0 && area[1] > 0;
  }

  /** body の box が使える大きさ [幅, 高さ]。labelSheet の帳票ではラベル1枚分、それ以外は描ける領域。 */
  static double[] bodyArea(JsonObject definition) {
    JsonObject pagination = definition.object("pagination");
    if ("labelSheet".equals(pagination.string("mode"))) {
      return new double[] {pagination.number("labelWidthMm"), pagination.number("labelHeightMm")};
    }
    return contentArea(definition);
  }

  /**
   * box の中に置いた部品の右端と下端 [右端, 下端]。位置や大きさが未指定なら null（未指定の誤りは PlacementRule が知らせる）。
   *
   * @param rowsPerPage fixedTable の高さに数える1ページの行数
   */
  static double[] extentInBox(JsonObject component, int rowsPerPage) {
    String type = component.string("type");
    if ("line".equals(type)) {
      return new double[] {
        Math.max(component.number("xMm"), component.number("toXMm")),
        Math.max(component.number("yMm"), component.number("toYMm"))
      };
    }
    if ("fixedTable".equals(type)) {
      double width = 0;
      for (JsonObject column : component.objects("columns")) {
        width += column.number("widthMm");
      }
      double height =
          component.number("headerHeightMm", Defaults.FIXED_TABLE_HEADER_HEIGHT_MM) + component.number("rowHeightMm") * rowsPerPage;
      return new double[] {component.number("xMm") + width, component.number("yMm") + height};
    }
    if (!component.has("xMm") || !component.has("yMm") || !component.has("widthMm") || !component.has("heightMm")) {
      return null;
    }
    return new double[] {
      component.number("xMm") + component.number("widthMm"), component.number("yMm") + component.number("heightMm")
    };
  }
}
