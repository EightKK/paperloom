package dev.paperloom.pdf.barcode;

import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * GS1 の AI の規則の表（同じフォルダの gs1-syntax.json）。bwip-js が使う BWIPP の表から npm run gs1-syntax で作る。
 * 規則を Java に書き写さずに同じ表を読むのは、ブラウザ（bwip-js）と受け付ける値をそろえるため。
 */
final class Gs1Syntax {

  /**
   * AI のデータの1つの部分。データは部分ごとに、前から最大の文字数ずつ分けて確かめる。
   *
   * @param checks 文字の集合の検査と、表に書かれた検査（この順に確かめる）
   */
  record Part(int min, int max, boolean optional, List<Gs1Linter> checks) {}

  /**
   * 1つの AI の規則。
   *
   * @param exclusive 一緒に使えない AI。4桁で末尾が n のものは、n を任意の数字とする（310n、31nn など）
   * @param requisites 必要な AI。外側の各要素をすべて満たす。各要素は候補の並びで、どれか1つの候補の AI が
   *     すべてそろえば満たす
   */
  record Rule(List<Part> parts, List<String> exclusive, List<List<List<String>>> requisites) {}

  private static final String RESOURCE = "gs1-syntax.json";

  private final Map<String, Rule> rules;
  private final Set<String> fixedLengthPrefixes;

  private Gs1Syntax(Map<String, Rule> rules, Set<String> fixedLengthPrefixes) {
    this.rules = rules;
    this.fixedLengthPrefixes = fixedLengthPrefixes;
  }

  /** 表。最初に使うときに一度だけ読む。 */
  static Gs1Syntax get() {
    return Holder.INSTANCE;
  }

  /** AI の規則。表にない AI なら空。 */
  Optional<Rule> rule(String ai) {
    return Optional.ofNullable(rules.get(ai));
  }

  /** データの長さが決まっている AI か（後ろに区切りの FNC1 が要らない）。BWIPP と同じく、AI の先頭2桁で決める。 */
  boolean isFixedLength(String ai) {
    return ai.length() >= 2 && fixedLengthPrefixes.contains(ai.substring(0, 2));
  }

  private static final class Holder {
    private static final Gs1Syntax INSTANCE = load();
  }

  private static Gs1Syntax load() {
    JsonObject root = Json.parseObject(readResource());
    Gs1Linters linters = new Gs1Linters(root.object("characterSets"), root.object("codeLists"));
    Map<String, Rule> rules = new HashMap<>();
    root.object("ais").asMap().forEach((ai, rule) -> rules.put(ai, ruleOf(JsonObject.of(rule), linters)));
    return new Gs1Syntax(Map.copyOf(rules), Set.copyOf(strings(root.list("fixedLengthPrefixes"))));
  }

  private static String readResource() {
    try (InputStream input = Gs1Syntax.class.getResourceAsStream(RESOURCE)) {
      if (input == null) {
        throw new IllegalStateException("GS1 の AI の規則の表 " + RESOURCE + " がありません");
      }
      return new String(input.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  private static Rule ruleOf(JsonObject rule, Gs1Linters linters) {
    List<Part> parts = new ArrayList<>();
    for (JsonObject part : rule.objects("parts")) {
      List<Gs1Linter> checks = new ArrayList<>();
      checks.add(linters.characterSet(part.string("cset")));
      strings(part.list("linters")).forEach(name -> checks.add(linters.byName(name)));
      parts.add(new Part((int) part.number("min"), (int) part.number("max"), (Boolean) part.raw("opt"), List.copyOf(checks)));
    }
    List<List<List<String>>> requisites = new ArrayList<>();
    for (Object requisite : rule.list("req")) {
      requisites.add(((List<?>) requisite).stream().map(Gs1Syntax::strings).toList());
    }
    return new Rule(List.copyOf(parts), strings(rule.list("ex")), List.copyOf(requisites));
  }

  private static List<String> strings(Object items) {
    return ((List<?>) items).stream().map(item -> (String) item).toList();
  }
}
