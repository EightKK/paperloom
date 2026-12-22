package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 部品を置ける場所と、置き場所ごとに必須の項目を確かめる（core の validation/rules/placement-rule.ts・
 * placement-size-checks.ts と同じ規則・同じ順）。
 * body（page）に置けるのは box だけで、これは {@link PaginationRule} で確かめる。
 */
public final class PlacementRule {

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
  /** 置ける場所を知らせるときの並び（page は body の box だけなので知らせない）。 */
  private static final List<String> PLACEMENT_ORDER = List.of("box", "stack", "row");
  /** box の中で xMm・yMm・widthMm・heightMm がすべて必要な部品。 */
  private static final Set<String> POSITIONED = Set.of("box", "stack", "row", "text", "rect", "image", "barcode");
  /** どこに置いても widthMm・heightMm が必要な部品。 */
  private static final Set<String> ALWAYS_SIZED = Set.of("image", "barcode");

  private PlacementRule() {}

  public static List<Issue> check(List<ComponentVisit> visits) {
    List<Issue> issues = new ArrayList<>();
    for (ComponentVisit visit : visits) {
      issues.addAll(placement(visit));
    }
    return issues;
  }

  private static List<Issue> placement(ComponentVisit visit) {
    String placement = visit.placement();
    if ("page".equals(placement)) {
      return body(visit);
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
      // カスタマバーコードはバーと間隔の比が規格で決まっているので、moduleMm で描けない。
      issues.add(
          Issue.error(
              "layout.module_not_supported",
              visit.path() + "/moduleMm",
              "moduleMm は japanpost（カスタマバーコード）には使えません。バーと間隔の比が規格で決まっているため、枠の大きさで決めます"));
    }
    return issues;
  }

  /**
   * 用紙いっぱいに描く body に書いた、使われない位置（xMm・yMm）と weight。誤りにすると、今まで使えていた帳票定義が
   * 使えなくなるので、警告で知らせる。大きさ（widthMm・heightMm）は、部品がはみ出さないかの検証に使うので知らせない。
   */
  private static List<Issue> body(ComponentVisit visit) {
    // box でない body は、PaginationRule が layout.body_must_be_box で知らせる。
    if (!"box".equals(visit.type())) {
      return List.of();
    }
    JsonObject body = visit.component();
    List<Issue> issues = new ArrayList<>();
    if (body.has("xMm") || body.has("yMm")) {
      issues.add(
          Issue.warning(
              "layout.position_not_allowed",
              visit.path(),
              "body の xMm・yMm は使われません。本体は、描ける領域（用紙の余白の内側。labelSheet ではラベル1枚）いっぱいに描きます。位置を決めたい部品は、body の中の box に置いてください"));
    }
    if (body.has("weight")) {
      issues.add(
          Issue.warning(
              "layout.weight_outside_row", visit.path(), "body の weight は使われません。weight は row の子でだけ使えます"));
    }
    return issues;
  }

  private static List<Issue> position(JsonObject component, String type, String placement, String path) {
    // line と fixedTable の座標はスキーマで必須。spacer などはそもそも座標を持たない。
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
    return List.of(
        Issue.error("layout.size_required", path, type + " には " + String.join("・", missing) + " が必要です" + sizeReasonOf(component)));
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
    // 桁枠は widthMm を枠の数で等分するので、どこに置いても幅が要る。
    if ("text".equals(type) && component.has("cells") && !hasWidth) {
      return List.of("widthMm（cells を使うとき）");
    }
    // box の子は座標で置くので、流し込みの中でも高さが決まっていないと描けない。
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

  /** 縦書きや回転のために大きさが要るとき、その理由を添える。 */
  private static String sizeReasonOf(JsonObject component) {
    if (isVertical(component)) {
      return "（縦書きの文字は、枠の大きさが決まっていないと行を並べられません）";
    }
    if (isRotated(component)) {
      return "（回す部品は、回した後の枠の大きさを指定します）";
    }
    return "";
  }

  private static boolean isVertical(JsonObject component) {
    return "text".equals(component.string("type")) && "vertical".equals(component.string("writingMode", Defaults.WRITING_MODE));
  }

  /** 回す部品（rotateDeg が 0 以外）か。回した後の枠を決めるには幅と高さが要る。 */
  private static boolean isRotated(JsonObject component) {
    return component.number("rotateDeg", Defaults.ROTATE_DEG) != 0;
  }
}
