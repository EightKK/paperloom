package dev.paperloom.pdf.definition;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 帳票定義。中身は JSON のまま持ち、よく使う項目だけを読みやすくする。
 * 必須の項目がない・型が違う定義は、読むときに IllegalArgumentException になる。
 */
public final class FormDefinition {

  /** 用紙。 */
  public record Paper(double widthMm, double heightMm, double marginMm) {

    /** 余白を除いた、描ける領域の幅。 */
    public double contentWidthMm() {
      return widthMm - marginMm * 2;
    }

    /** 余白を除いた、描ける領域の高さ。 */
    public double contentHeightMm() {
      return heightMm - marginMm * 2;
    }
  }

  private final JsonObject root;
  private final List<Issue> resolveIssues;
  private final List<ResolvedPart> parts;
  private final List<ResolvedOverride> overrides;
  private final Map<String, JsonObject> detailConditions;

  public FormDefinition(JsonObject root) {
    this(root, List.of(), List.of(), List.of());
  }

  /**
   * @param resolveIssues 派生定義を重ねたときに分かった問題（基の定義にない名前の書式・文言など）。
   *     重ねた後の JSON には残らないので、検証の結果に含めるために持っておく
   * @param parts 組み込んだ共通部品
   * @param overrides 派生定義で変えた部品の属性
   */
  FormDefinition(
      JsonObject root, List<Issue> resolveIssues, List<ResolvedPart> parts, List<ResolvedOverride> overrides) {
    this.root = root;
    this.parts = List.copyOf(parts);
    this.overrides = List.copyOf(overrides);
    this.resolveIssues = List.copyOf(resolveIssues);
    // ページごとに参照するので、読み込んだときに1回だけ作る。
    this.detailConditions = readDetailConditions(root);
  }

  public JsonObject json() {
    return root;
  }

  /** 派生定義を重ねたときに分かった問題。派生定義でなければ空。 */
  public List<Issue> resolveIssues() {
    return resolveIssues;
  }

  /** 組み込んだ共通部品（親から子、上から順）。使っていなければ空。 */
  public List<ResolvedPart> parts() {
    return parts;
  }

  /** 派生定義で変えた部品の属性。派生定義でなければ空。 */
  public List<ResolvedOverride> overrides() {
    return overrides;
  }

  public String id() {
    return root.string("id");
  }

  public int version() {
    return root.integer("version", 1);
  }

  public String title() {
    return root.string("title");
  }

  public Paper paper() {
    JsonObject paper = root.object("paper");
    return new Paper(paper.number("widthMm"), paper.number("heightMm"), paper.number("marginMm"));
  }

  public JsonObject pagination() {
    return root.object("pagination");
  }

  /** ページの分け方（single・flow・fixedRows・labelSheet）。 */
  public String mode() {
    return pagination().string("mode");
  }

  public JsonObject body() {
    return root.object("body");
  }

  /** 帳票全体の書体。省略したときはアプリの既定（gothic）。 */
  public String font() {
    return root.string("font", Defaults.FONT);
  }

  /** 名前を付けた書式。 */
  public Map<String, JsonObject> formats() {
    Map<String, JsonObject> result = new LinkedHashMap<>();
    root.entries("formats").forEach((name, value) -> result.put(name, JsonObject.of(value)));
    return result;
  }

  /** 用紙の下地（background）。なければ null。 */
  public JsonObject background() {
    return root.has("background") ? root.object("background") : null;
  }

  /** 透かし（watermark）。なければ null。 */
  public JsonObject watermark() {
    return root.has("watermark") ? root.object("watermark") : null;
  }

  /** 複写式の部（copies）。なければ空。 */
  public List<JsonObject> copies() {
    return root.has("copies") ? root.objects("copies") : List.of();
  }

  /** 一覧の名前と、その一覧の明細の行の条件（inputs.lists の detailWhen）。条件のない一覧は含めない。 */
  public Map<String, JsonObject> detailConditions() {
    return detailConditions;
  }

  /**
   * 形を確かめる前に作るので、形の違う定義（inputs が配列、一覧がオブジェクトでないなど）でも例外にしない。
   * 形の誤りは検証（PaperloomValidator）が schema.invalid として返し、その定義は描かない。
   */
  private static Map<String, JsonObject> readDetailConditions(JsonObject root) {
    Map<String, JsonObject> result = new LinkedHashMap<>();
    if (!(root.raw("inputs") instanceof Map<?, ?> inputs) || !(inputs.get("lists") instanceof Map<?, ?> lists)) {
      return Map.of();
    }
    for (Map.Entry<?, ?> entry : lists.entrySet()) {
      if (entry.getValue() instanceof Map<?, ?> list && list.get("detailWhen") instanceof Map<?, ?> condition) {
        result.put(String.valueOf(entry.getKey()), JsonObject.of(condition));
      }
    }
    return Map.copyOf(result);
  }

  /** 名前を付けた文言。 */
  public Map<String, String> texts() {
    Map<String, String> result = new LinkedHashMap<>();
    root.entries("texts").forEach((name, value) -> result.put(name, String.valueOf(value)));
    return result;
  }
}
