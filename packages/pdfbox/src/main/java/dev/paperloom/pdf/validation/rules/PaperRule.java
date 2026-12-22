package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.values.ScalarValues;
import java.util.List;

/**
 * 用紙から余白を除いた、描ける領域があることを確かめる（core の validation/rules/paper-rule.ts と同じ規則）。
 * 余白が用紙の幅か高さの半分以上あると、どの部品も置けない。flow の帳票では、内容が1ページに入らないまま
 * ページを作り続け、メモリを使い果たしていた。描ける領域がないときの部品・body・ラベルの並びのはみ出しは、
 * 同じ誤りの言い換えなので、BoundsRule・PaginationRule・LabelSheetRule は領域の大きさと比べない。
 */
public final class PaperRule {

  private PaperRule() {}

  public static List<Issue> check(JsonObject definition) {
    if (Geometry.hasDrawableArea(definition)) {
      return List.of();
    }
    JsonObject paper = definition.object("paper");
    return List.of(
        Issue.error(
            "layout.out_of_bounds",
            "/paper/marginMm",
            "余白（marginMm）が用紙の幅か高さの半分以上あり、描ける領域がありません（用紙 "
                + ScalarValues.toJsString(paper.raw("widthMm"))
                + "×"
                + ScalarValues.toJsString(paper.raw("heightMm"))
                + "mm、余白 "
                + ScalarValues.toJsString(paper.raw("marginMm"))
                + "mm）。marginMm を小さくしてください"));
  }
}
