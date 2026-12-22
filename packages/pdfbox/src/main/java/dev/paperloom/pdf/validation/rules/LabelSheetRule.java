package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.pagination.LabelGrid;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.values.ScalarValues;
import java.util.ArrayList;
import java.util.List;

/**
 * ラベル用紙（labelSheet）の面の並びを確かめる（core の validation/rules/label-sheet-rule.ts と同じ規則・同じ順）。
 * 面の位置は、描くときと同じ {@link LabelGrid} で求める。
 *
 * <ul>
 *   <li>隣り合うラベルが重ならないこと（送りがラベルの大きさ以上）
 *   <li>すべての面が用紙の描ける領域に収まること
 * </ul>
 */
public final class LabelSheetRule {

  private static final String PAGINATION_PATH = "/pagination";

  private LabelSheetRule() {}

  public static List<Issue> check(JsonObject definition) {
    JsonObject pagination = definition.object("pagination");
    if (!"labelSheet".equals(pagination.string("mode"))) {
      return List.of();
    }
    LabelGrid grid = LabelGrid.of(pagination);
    List<Issue> issues = new ArrayList<>();
    issues.addAll(overlap(pagination, grid));
    issues.addAll(gridInsidePaper(definition, grid));
    return issues;
  }

  private static List<Issue> overlap(JsonObject pagination, LabelGrid grid) {
    boolean overlapsX = grid.columns() > 1 && grid.pitchXMm() + MmTolerance.LABEL_GRID_TOLERANCE_MM < grid.labelWidthMm();
    boolean overlapsY = grid.rows() > 1 && grid.pitchYMm() + MmTolerance.LABEL_GRID_TOLERANCE_MM < grid.labelHeightMm();
    if (!overlapsX && !overlapsY) {
      return List.of();
    }
    return List.of(
        Issue.error(
            "layout.labels_overlap",
            PAGINATION_PATH,
            "隣り合うラベルが重なります。pitchXMm・pitchYMm をラベルの大きさ（"
                + ScalarValues.toJsString(pagination.raw("labelWidthMm"))
                + "×"
                + ScalarValues.toJsString(pagination.raw("labelHeightMm"))
                + "mm）以上にしてください"));
  }

  private static List<Issue> gridInsidePaper(JsonObject definition, LabelGrid grid) {
    // 描ける領域がないときは、PaperRule が余白の誤りとして知らせる。
    if (!Geometry.hasDrawableArea(definition)) {
      return List.of();
    }
    double[] area = Geometry.contentArea(definition);
    double[] extent = grid.extentMm();
    if (extent[0] <= area[0] + MmTolerance.LABEL_GRID_TOLERANCE_MM && extent[1] <= area[1] + MmTolerance.LABEL_GRID_TOLERANCE_MM) {
      return List.of();
    }
    return List.of(
        Issue.error(
            "layout.out_of_bounds",
            PAGINATION_PATH,
            "ラベルの並びが用紙の描ける領域（" + MmTolerance.round(area[0]) + "×" + MmTolerance.round(area[1]) + "mm）からはみ出します（右端 "
                + MmTolerance.round(extent[0]) + "mm・下端 " + MmTolerance.round(extent[1]) + "mm）"));
  }
}
