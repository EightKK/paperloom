package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.pagination.Paginator;
import dev.paperloom.pdf.validation.Issue;
import java.util.ArrayList;
import java.util.List;

/**
 * box の中に置いた部品が、box（body なら用紙の描ける領域）からはみ出していないかを確かめる
 * （core の validation/rules/bounds-rule.ts と同じ規則・同じ順）。box の幅や高さが決まっていない場合
 * （stack の中で大きさを省略した box）は、その方向を比べない。
 */
public final class BoundsRule {

  private BoundsRule() {}

  public static List<Issue> check(JsonObject definition, List<ComponentVisit> visits) {
    List<Issue> issues = new ArrayList<>();
    for (ComponentVisit visit : visits) {
      if ("box".equals(visit.placement()) && visit.parent() != null) {
        issues.addAll(bounds(definition, visit));
      }
    }
    return issues;
  }

  private static List<Issue> bounds(JsonObject definition, ComponentVisit visit) {
    JsonObject parent = visit.parent();
    if (!"box".equals(parent.string("type"))) {
      return List.of();
    }
    int rowsPerPage = Paginator.fixedTableRows(definition.object("pagination"));
    double[] extent = Geometry.extentInBox(visit.component(), rowsPerPage);
    if (extent == null) {
      return List.of();
    }
    Double width = parent.numberOrNull("widthMm");
    Double height = parent.numberOrNull("heightMm");
    if (ComponentVisit.BODY_PATH.equals(parentPath(visit.path()))) {
      // body の box は、大きさを省略すると用紙の描ける領域（labelSheet ではラベル1枚）いっぱいになる。
      // 描ける領域がない（余白が大きすぎる）ときは PaperRule が知らせるので、その大きさとは比べない。
      double[] area = Geometry.bodyArea(definition);
      width = width == null ? positiveOrNull(area[0]) : width;
      height = height == null ? positiveOrNull(area[1]) : height;
    }
    List<String> overflows = new ArrayList<>();
    if (width != null && extent[0] > width + MmTolerance.TOLERANCE_MM) {
      overflows.add("右端 " + MmTolerance.round(extent[0]) + "mm が幅 " + MmTolerance.round(width) + "mm を超えています");
    }
    if (height != null && extent[1] > height + MmTolerance.TOLERANCE_MM) {
      overflows.add("下端 " + MmTolerance.round(extent[1]) + "mm が高さ " + MmTolerance.round(height) + "mm を超えています");
    }
    if (overflows.isEmpty()) {
      return List.of();
    }
    return List.of(Issue.error("layout.out_of_bounds", visit.path(), "box からはみ出しています。" + String.join("。", overflows)));
  }

  private static Double positiveOrNull(double valueMm) {
    return valueMm > 0 ? valueMm : null;
  }

  /** 部品の場所から、親の部品の場所を求める（/body/children/2 なら /body）。 */
  private static String parentPath(String path) {
    int index = path.lastIndexOf("/children/");
    return index < 0 ? "" : path.substring(0, index);
  }
}
