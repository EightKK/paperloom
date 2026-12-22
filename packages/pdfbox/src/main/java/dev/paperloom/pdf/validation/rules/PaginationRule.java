package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.validation.Issue;
import java.util.ArrayList;
import java.util.List;

/**
 * ページの分け方（pagination）と body の組み合わせを確かめる（core の validation/rules/pagination-rule.ts と同じ規則・同じ順）。
 */
public final class PaginationRule {

  /** ページ番号と本文の間に最低限あける距離（mm）。 */
  private static final double PAGE_NUMBER_CLEARANCE_MM = 2;

  private PaginationRule() {}

  public static List<Issue> check(JsonObject definition, List<ComponentVisit> visits) {
    List<Issue> issues = new ArrayList<>();
    issues.addAll(bodyIsBox(definition));
    issues.addAll(bodySize(definition));
    issues.addAll(fixedTables(definition, visits));
    issues.addAll(paginationList(definition));
    issues.addAll(pageNumberMargin(definition));
    return issues;
  }

  private static String modeOf(JsonObject definition) {
    return definition.object("pagination").string("mode");
  }

  private static List<Issue> bodyIsBox(JsonObject definition) {
    String mode = modeOf(definition);
    if ("flow".equals(mode) || "box".equals(definition.object("body").string("type"))) {
      return List.of();
    }
    return List.of(Issue.error("layout.body_must_be_box", ComponentVisit.BODY_PATH, mode + " の帳票では body を box にしてください"));
  }

  private static List<Issue> bodySize(JsonObject definition) {
    String mode = modeOf(definition);
    JsonObject body = definition.object("body");
    if ("flow".equals(mode) || !"box".equals(body.string("type"))) {
      return List.of();
    }
    // 描ける領域がないときは、PaperRule が余白の誤りとして知らせる（labelSheet ではラベル1枚と比べるので確かめる）。
    if (!"labelSheet".equals(mode) && !Geometry.hasDrawableArea(definition)) {
      return List.of();
    }
    double[] area = Geometry.bodyArea(definition);
    // 余白を引いた領域は小数の誤差を含むので、部品のはみ出しと同じ幅を許す。
    boolean tooWide = body.has("widthMm") && body.number("widthMm") > area[0] + MmTolerance.TOLERANCE_MM;
    boolean tooTall = body.has("heightMm") && body.number("heightMm") > area[1] + MmTolerance.TOLERANCE_MM;
    if (!tooWide && !tooTall) {
      return List.of();
    }
    String name = "labelSheet".equals(mode) ? "ラベル1枚" : "用紙の描ける領域";
    return List.of(
        Issue.error(
            "layout.out_of_bounds",
            ComponentVisit.BODY_PATH,
            "body の box が、" + name + "（" + MmTolerance.round(area[0]) + "×" + MmTolerance.round(area[1]) + "mm）より大きくなっています"));
  }

  private static List<Issue> fixedTables(JsonObject definition, List<ComponentVisit> visits) {
    List<ComponentVisit> tables = visits.stream().filter(visit -> "fixedTable".equals(visit.type())).toList();
    JsonObject pagination = definition.object("pagination");
    if (!"fixedRows".equals(pagination.string("mode"))) {
      return tables.stream()
          .map(visit -> Issue.error("layout.fixed_table_count", visit.path(), "fixedTable は fixedRows の帳票でだけ使えます"))
          .toList();
    }
    if (tables.size() != 1) {
      return List.of(
          Issue.error(
              "layout.fixed_table_count",
              ComponentVisit.BODY_PATH,
              "fixedRows の帳票には fixedTable を1つだけ置いてください（現在 " + tables.size() + " 個）"));
    }
    ComponentVisit table = tables.get(0);
    String list = pagination.string("list");
    if (list.equals(table.component().string("source"))) {
      return List.of();
    }
    return List.of(
        Issue.error(
            "layout.fixed_table_source_mismatch",
            table.path() + "/source",
            "fixedTable の source を pagination.list と同じ「" + list + "」にしてください"));
  }

  private static List<Issue> paginationList(JsonObject definition) {
    JsonObject pagination = definition.object("pagination");
    if (!"fixedRows".equals(pagination.string("mode"))) {
      return List.of();
    }
    return ReferenceChecks.listExists(definition, pagination.string("list"), "/pagination/list");
  }

  private static List<Issue> pageNumberMargin(JsonObject definition) {
    JsonObject pagination = definition.object("pagination");
    if (!"flow".equals(pagination.string("mode")) || !pagination.has("pageNumber")) {
      return List.of();
    }
    double fontPt = pagination.object("pageNumber").number("fontPt", Defaults.PAGE_NUMBER_FONT_PT);
    double needed = Units.ptToMm(fontPt) + PAGE_NUMBER_CLEARANCE_MM;
    if (definition.object("paper").number("marginMm") >= needed) {
      return List.of();
    }
    return List.of(
        Issue.warning(
            "layout.page_number_margin",
            "/paper/marginMm",
            "ページ番号を余白に表示するには marginMm を " + (int) Math.ceil(needed) + "mm 以上にしてください"));
  }
}
