package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 用紙全体にかかわる設定（background・watermark・copies）を確かめる（core の validation/rules/sheet-options-rule.ts と
 * 同じ規則・同じ順）。透かしの when は {@link ConditionRule} で確かめる。
 *
 * <ul>
 *   <li>下地と透かしは、ページの大きさが決まる帳票（flow 以外）でだけ使える
 *   <li>下地は用紙全体に敷くので、用紙の余白は 0
 *   <li>透かしは text か field のどちらか1つで、field の参照がその帳票で使えること
 *   <li>部（copies）の id が重ならないこと
 * </ul>
 */
public final class SheetOptionsRule {

  private SheetOptionsRule() {}

  public static List<Issue> check(JsonObject definition) {
    List<Issue> issues = new ArrayList<>();
    issues.addAll(flowSupport(definition));
    issues.addAll(backgroundMargin(definition));
    issues.addAll(watermarkSource(definition));
    issues.addAll(copyIds(definition));
    return issues;
  }

  private static List<Issue> flowSupport(JsonObject definition) {
    if (!"flow".equals(definition.object("pagination").string("mode"))) {
      return List.of();
    }
    List<Issue> issues = new ArrayList<>();
    for (String name : List.of("background", "watermark")) {
      if (definition.has(name)) {
        issues.add(
            Issue.error(
                "layout.flow_not_supported", "/" + name, name + " は flow の帳票では使えません。改ページの位置が決まらず、ページごとに描けないためです"));
      }
    }
    return issues;
  }

  private static List<Issue> backgroundMargin(JsonObject definition) {
    if (!definition.has("background") || definition.object("paper").number("marginMm") == 0) {
      return List.of();
    }
    return List.of(
        Issue.error(
            "layout.background_margin",
            "/paper/marginMm",
            "下地（background）を使う帳票では marginMm を 0 にしてください。下地は用紙全体に敷き、ブラウザは余白の領域に描けないためです。部品の位置は用紙の左上から測ります"));
  }

  private static List<Issue> watermarkSource(JsonObject definition) {
    if (!definition.has("watermark")) {
      return List.of();
    }
    JsonObject watermark = definition.object("watermark");
    List<Issue> sourceIssues =
        ExactlyOneOf.check(watermark, List.of("text", "field"), "/watermark", "watermark には text か field のどちらか1つを指定してください");
    if (!sourceIssues.isEmpty() || !watermark.has("field")) {
      return sourceIssues;
    }
    return ReferenceChecks.scopeReference(definition, watermark.string("field"), "/watermark/field");
  }

  private static List<Issue> copyIds(JsonObject definition) {
    List<Issue> issues = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    List<JsonObject> copies = definition.has("copies") ? definition.objects("copies") : List.of();
    for (int index = 0; index < copies.size(); index++) {
      String id = copies.get(index).string("id");
      if (!seen.add(id)) {
        issues.add(Issue.error("reference.duplicate_id", "/copies/" + index + "/id", "部の id「" + id + "」が重複しています"));
      }
    }
    return issues;
  }
}
