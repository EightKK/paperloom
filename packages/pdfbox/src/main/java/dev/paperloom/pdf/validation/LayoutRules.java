package dev.paperloom.pdf.validation;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.values.ScalarValues;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 部品の置き場所・大きさ・はみ出し、ページの分け方とラベル用紙の並びを確かめる
 * （帳票定義の形式の規則のうち、置き場所・ページの分け方・はみ出し・ラベル用紙にかかわるもの）。
 */
final class LayoutRules {

  private static final Map<String, Set<String>> ALLOWED_PLACEMENTS =
      Map.ofEntries(
          Map.entry("box", Set.of("page", "box", "stack", "row")),
          Map.entry("stack", Set.of("box", "stack", "row")),
          Map.entry("row", Set.of("box", "stack", "row")),
          Map.entry("text", Set.of("box", "stack", "row")),
          Map.entry("line", Set.of("box")),
          Map.entry("rect", Set.of("box")),
          Map.entry("rule", Set.of("stack")),
          Map.entry("spacer", Set.of("stack", "row")),
          Map.entry("image", Set.of("box", "stack", "row")),
          Map.entry("barcode", Set.of("box", "stack", "row")),
          Map.entry("table", Set.of("stack")),
          Map.entry("fixedTable", Set.of("box")));
  private static final Map<String, String> PLACEMENT_NAMES =
      Map.of(
          "page", "帳票の本体（body）",
          "box", "box の中",
          "stack", "stack の中（flow の帳票の body を含む）",
          "row", "row の中");
  private static final List<String> PLACEMENT_ORDER = List.of("box", "stack", "row");
  /** box の中で xMm・yMm・widthMm・heightMm がすべて必要な部品。 */
  private static final Set<String> POSITIONED = Set.of("box", "stack", "row", "text", "rect", "image", "barcode");
  /** どこに置いても widthMm・heightMm が必要な部品。 */
  private static final Set<String> ALWAYS_SIZED = Set.of("image", "barcode");
  private static final double TOLERANCE_MM = 0.01;
  private static final double EPSILON_MM = 0.001;
  private static final double PAGE_NUMBER_CLEARANCE_MM = 2;
  private static final double DEFAULT_PAGE_NUMBER_FONT_PT = 9;
  private static final double FIXED_TABLE_HEADER_HEIGHT_MM = 6;

  private LayoutRules() {}

  static List<Issue> check(JsonObject definition, List<ComponentVisit> visits) {
    List<Issue> issues = new ArrayList<>();
    issues.addAll(pagination(definition, visits));
    issues.addAll(labelSheet(definition));
    for (ComponentVisit visit : visits) {
      issues.addAll(placement(visit));
    }
    for (ComponentVisit visit : visits) {
      if ("box".equals(visit.placement()) && visit.parent() != null) {
        issues.addAll(bounds(definition, visit));
      }
    }
    return issues;
  }

  // ---- 置き場所と大きさ ----

  private static List<Issue> placement(ComponentVisit visit) {
    String placement = visit.placement();
    if ("page".equals(placement)) {
      return List.of();
    }
    JsonObject component = visit.component();
    String type = visit.type();
    Set<String> allowed = ALLOWED_PLACEMENTS.getOrDefault(type, Set.of());
    if (!allowed.contains(placement)) {
      List<String> names = new ArrayList<>();
      for (String name : PLACEMENT_ORDER) {
        if (allowed.contains(name)) {
          names.add(PLACEMENT_NAMES.get(name));
        }
      }
      return List.of(
          Issue.error(
              "layout.not_allowed_here",
              visit.path(),
              type + " は" + PLACEMENT_NAMES.get(placement) + "に置けません。置ける場所：" + String.join("、", names)));
    }
    List<Issue> issues = new ArrayList<>();
    issues.addAll(position(component, type, placement, visit.path()));
    issues.addAll(size(component, type, placement, visit.path()));
    if (!"row".equals(placement) && component.has("weight")) {
      issues.add(Issue.error("layout.weight_outside_row", visit.path(), "weight は row の子でだけ使えます"));
    }
    if ("text".equals(type) && isVertical(component) && component.has("cells")) {
      issues.add(
          Issue.error(
              "layout.vertical_text_cells",
              visit.path() + "/cells",
              "cells は横書きの文字でだけ使えます。縦書き（writingMode: vertical）では使えません"));
    }
    if ("barcode".equals(type) && "japanpost".equals(component.string("symbology")) && component.has("moduleMm")) {
      issues.add(
          Issue.error(
              "layout.module_not_supported",
              visit.path() + "/moduleMm",
              "moduleMm は japanpost（カスタマバーコード）には使えません。バーと間隔の比が規格で決まっているため、枠の大きさで決めます"));
    }
    return issues;
  }

  private static List<Issue> position(JsonObject component, String type, String placement, String path) {
    if (!POSITIONED.contains(type)) {
      return List.of();
    }
    boolean hasX = component.has("xMm");
    boolean hasY = component.has("yMm");
    if ("box".equals(placement)) {
      return hasX && hasY ? List.of() : List.of(Issue.error("layout.position_required", path, "box の中では xMm と yMm が必要です"));
    }
    if (!hasX && !hasY) {
      return List.of();
    }
    return List.of(
        Issue.error(
            "layout.position_not_allowed", path, "xMm・yMm は box の中でだけ使えます。stack・row の中では並び順で位置が決まります"));
  }

  private static List<Issue> size(JsonObject component, String type, String placement, String path) {
    List<String> missing = missingSizes(component, type, placement);
    if (missing.isEmpty()) {
      return List.of();
    }
    String reason = "";
    if (isVertical(component)) {
      reason = "（縦書きの文字は、枠の大きさが決まっていないと行を並べられません）";
    } else if (isRotated(component)) {
      reason = "（回す部品は、回した後の枠の大きさを指定します）";
    }
    return List.of(Issue.error("layout.size_required", path, type + " には " + String.join("・", missing) + " が必要です" + reason));
  }

  private static List<String> missingSizes(JsonObject component, String type, String placement) {
    boolean hasWidth = component.has("widthMm");
    boolean hasHeight = component.has("heightMm");
    boolean needsBoth =
        ("box".equals(placement) && POSITIONED.contains(type))
            || ALWAYS_SIZED.contains(type)
            || isVertical(component)
            || isRotated(component);
    if (needsBoth) {
      List<String> missing = new ArrayList<>();
      if (!hasWidth) {
        missing.add("widthMm");
      }
      if (!hasHeight) {
        missing.add("heightMm");
      }
      return missing;
    }
    if ("text".equals(type) && component.has("cells") && !hasWidth) {
      return List.of("widthMm（cells を使うとき）");
    }
    if ("box".equals(type) && !hasHeight) {
      return List.of("heightMm");
    }
    if ("spacer".equals(type) && "stack".equals(placement) && !hasHeight) {
      return List.of("heightMm");
    }
    if ("spacer".equals(type) && "row".equals(placement) && !hasWidth && !component.has("weight")) {
      return List.of("widthMm か weight");
    }
    return List.of();
  }

  private static boolean isVertical(JsonObject component) {
    return "text".equals(component.string("type")) && "vertical".equals(component.string("writingMode", "horizontal"));
  }

  private static boolean isRotated(JsonObject component) {
    return component.number("rotateDeg", 0) != 0;
  }

  // ---- はみ出し ----

  private static List<Issue> bounds(JsonObject definition, ComponentVisit visit) {
    JsonObject parent = visit.parent();
    if (!"box".equals(parent.string("type"))) {
      return List.of();
    }
    double[] extent = extentInBox(visit.component(), rowsPerPage(definition));
    if (extent == null) {
      return List.of();
    }
    Double width = parent.numberOrNull("widthMm");
    Double height = parent.numberOrNull("heightMm");
    if (parent == definition.object("body") || ComponentVisit.BODY_PATH.equals(parentPath(visit.path()))) {
      // body の box は、大きさを省略すると用紙の描ける領域（labelSheet ではラベル1枚）いっぱいになる。
      // 描ける領域がない（余白が大きすぎる）ときは PaperRule が知らせるので、その大きさとは比べない。
      double[] area = bodyArea(definition);
      width = width == null ? positiveOrNull(area[0]) : width;
      height = height == null ? positiveOrNull(area[1]) : height;
    }
    List<String> overflows = new ArrayList<>();
    if (width != null && extent[0] > width + TOLERANCE_MM) {
      overflows.add("右端 " + round(extent[0]) + "mm が幅 " + round(width) + "mm を超えています");
    }
    if (height != null && extent[1] > height + TOLERANCE_MM) {
      overflows.add("下端 " + round(extent[1]) + "mm が高さ " + round(height) + "mm を超えています");
    }
    if (overflows.isEmpty()) {
      return List.of();
    }
    return List.of(Issue.error("layout.out_of_bounds", visit.path(), "box からはみ出しています。" + String.join("。", overflows)));
  }

  private static Double positiveOrNull(double valueMm) {
    return valueMm > 0 ? valueMm : null;
  }

  private static String parentPath(String path) {
    int index = path.lastIndexOf("/children/");
    return index < 0 ? "" : path.substring(0, index);
  }

  /** box の中の部品の右端と下端。位置や大きさが未指定なら null。 */
  private static double[] extentInBox(JsonObject component, int rowsPerPage) {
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
          component.number("headerHeightMm", FIXED_TABLE_HEADER_HEIGHT_MM) + component.number("rowHeightMm") * rowsPerPage;
      return new double[] {component.number("xMm") + width, component.number("yMm") + height};
    }
    if (!component.has("xMm") || !component.has("yMm") || !component.has("widthMm") || !component.has("heightMm")) {
      return null;
    }
    return new double[] {
      component.number("xMm") + component.number("widthMm"), component.number("yMm") + component.number("heightMm")
    };
  }

  // ---- ページの分け方 ----

  private static List<Issue> pagination(JsonObject definition, List<ComponentVisit> visits) {
    List<Issue> issues = new ArrayList<>();
    JsonObject pagination = definition.object("pagination");
    String mode = pagination.string("mode");
    JsonObject body = definition.object("body");
    boolean bodyIsBox = "box".equals(body.string("type"));
    if (!"flow".equals(mode) && !bodyIsBox) {
      issues.add(Issue.error("layout.body_must_be_box", ComponentVisit.BODY_PATH, mode + " の帳票では body を box にしてください"));
    }
    // 描ける領域がないときは、PaperRule が余白の誤りとして知らせる（labelSheet ではラベル1枚と比べるので確かめる）。
    boolean hasArea = "labelSheet".equals(mode) || hasDrawableArea(definition);
    if (!"flow".equals(mode) && bodyIsBox && hasArea) {
      double[] area = bodyArea(definition);
      // 余白を引いた領域は小数の誤差を含む（30.4 - 3.3 * 2 は 23.799999999999997）ので、部品のはみ出しと同じ幅を許す。
      boolean tooWide = body.has("widthMm") && body.number("widthMm") > area[0] + TOLERANCE_MM;
      boolean tooTall = body.has("heightMm") && body.number("heightMm") > area[1] + TOLERANCE_MM;
      if (tooWide || tooTall) {
        String name = "labelSheet".equals(mode) ? "ラベル1枚" : "用紙の描ける領域";
        issues.add(
            Issue.error(
                "layout.out_of_bounds",
                ComponentVisit.BODY_PATH,
                "body の box が、" + name + "（" + round(area[0]) + "×" + round(area[1]) + "mm）より大きくなっています"));
      }
    }
    issues.addAll(fixedTables(definition, visits));
    if ("fixedRows".equals(mode) && !definition.optionalObject("inputs").flatMap(inputs -> inputs.optionalObject("lists")).map(lists -> lists.has(pagination.string("list"))).orElse(false)) {
      issues.add(Issue.error("reference.unknown_list", "/pagination/list", "一覧「" + pagination.string("list") + "」が inputs.lists にありません"));
    }
    if ("flow".equals(mode) && pagination.has("pageNumber")) {
      double fontPt = pagination.object("pageNumber").number("fontPt", DEFAULT_PAGE_NUMBER_FONT_PT);
      double needed = Units.ptToMm(fontPt) + PAGE_NUMBER_CLEARANCE_MM;
      if (definition.object("paper").number("marginMm") < needed) {
        issues.add(
            Issue.warning(
                "layout.page_number_margin",
                "/paper/marginMm",
                "ページ番号を余白に表示するには marginMm を " + (int) Math.ceil(needed) + "mm 以上にしてください"));
      }
    }
    return issues;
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

  // ---- ラベル用紙 ----

  private static List<Issue> labelSheet(JsonObject definition) {
    JsonObject pagination = definition.object("pagination");
    if (!"labelSheet".equals(pagination.string("mode"))) {
      return List.of();
    }
    List<Issue> issues = new ArrayList<>();
    double width = pagination.number("labelWidthMm");
    double height = pagination.number("labelHeightMm");
    double pitchX = pagination.number("pitchXMm", width);
    double pitchY = pagination.number("pitchYMm", height);
    int columns = pagination.integer("columns", 1);
    int rows = pagination.integer("rows", 1);
    boolean overlapsX = columns > 1 && pitchX + EPSILON_MM < width;
    boolean overlapsY = rows > 1 && pitchY + EPSILON_MM < height;
    if (overlapsX || overlapsY) {
      issues.add(
          Issue.error(
              "layout.labels_overlap",
              "/pagination",
              "隣り合うラベルが重なります。pitchXMm・pitchYMm をラベルの大きさ（"
                  + ScalarValues.toJsString(pagination.raw("labelWidthMm"))
                  + "×"
                  + ScalarValues.toJsString(pagination.raw("labelHeightMm"))
                  + "mm）以上にしてください"));
    }
    // 描ける領域がないときは、PaperRule が余白の誤りとして知らせる。
    if (!hasDrawableArea(definition)) {
      return issues;
    }
    double[] area = contentArea(definition);
    double right = pagination.number("offsetXMm", Defaults.LABEL_OFFSET_MM) + (columns - 1) * pitchX + width;
    double bottom = pagination.number("offsetYMm", Defaults.LABEL_OFFSET_MM) + (rows - 1) * pitchY + height;
    if (right > area[0] + EPSILON_MM || bottom > area[1] + EPSILON_MM) {
      issues.add(
          Issue.error(
              "layout.out_of_bounds",
              "/pagination",
              "ラベルの並びが用紙の描ける領域（" + round(area[0]) + "×" + round(area[1]) + "mm）からはみ出します（右端 "
                  + round(right) + "mm・下端 " + round(bottom) + "mm）"));
    }
    return issues;
  }

  // ---- 道具 ----

  static double[] contentArea(JsonObject definition) {
    JsonObject paper = definition.object("paper");
    double margin = paper.number("marginMm");
    return new double[] {paper.number("widthMm") - margin * 2, paper.number("heightMm") - margin * 2};
  }

  /** 描ける領域があるか（余白が用紙の幅・高さの半分より小さいか）。core の hasDrawableArea と同じ。 */
  static boolean hasDrawableArea(JsonObject definition) {
    double[] area = contentArea(definition);
    return area[0] > 0 && area[1] > 0;
  }

  private static double[] bodyArea(JsonObject definition) {
    JsonObject pagination = definition.object("pagination");
    if ("labelSheet".equals(pagination.string("mode"))) {
      return new double[] {pagination.number("labelWidthMm"), pagination.number("labelHeightMm")};
    }
    return contentArea(definition);
  }

  private static int rowsPerPage(JsonObject definition) {
    JsonObject pagination = definition.object("pagination");
    return "fixedRows".equals(pagination.string("mode")) ? pagination.integer("rowsPerPage", 0) : 0;
  }

  /**
   * 小数第2位までにした mm（core の roundMm と同じ。余計な 0 を付けない）。小数の計算誤差（30.4 - 3.3 * 2 が
   * 23.799999999999997 になるなど）をメッセージに出さない。
   */
  static String round(double valueMm) {
    return ScalarValues.toJsString(Math.round(valueMm * 100) / 100.0);
  }
}
