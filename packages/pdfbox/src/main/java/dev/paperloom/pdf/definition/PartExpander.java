package dev.paperloom.pdf.definition;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.IssueSource;
import dev.paperloom.pdf.validation.PartValidator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 帳票定義の中の共通部品を使う場所（part）を、共通部品の中身に置き換える（core の validation/parts/expand-parts.ts と
 * 同じ順・同じ問題）。帳票定義と共通部品の形は、展開の前に検証しておく。
 */
final class PartExpander {

  /**
   * 1つの帳票に組み込める共通部品の数（core の MAX_PARTS と同じ）。共通部品が共通部品を2つずつ使うと、段が増えるごとに
   * 数が倍になり、小さなファイルの組み合わせで展開が終わらなくなるので、上限で止める。
   */
  static final int MAX_PARTS = 200;

  private static final String BODY_PATH = "/body";

  /** 展開した帳票定義と、組み込んだ共通部品。issues が空でなければ、展開できていない。 */
  record Result(JsonObject definition, List<ResolvedPart> parts, List<Issue> issues) {}

  /** 展開しながら集めるもの。帳票と共通部品のファイルごとに1つ作る。 */
  private record Collected(
      Map<String, Object> formats, Map<String, Object> texts, List<ResolvedPart> parts, List<Issue> issues) {

    static Collected of(JsonObject file) {
      return new Collected(
          new LinkedHashMap<>(file.entries("formats")),
          new LinkedHashMap<>(file.entries("texts")),
          new ArrayList<>(),
          new ArrayList<>());
    }
  }

  /**
   * いま展開しているファイル。
   *
   * @param file 共通部品のファイル。帳票定義では null
   * @param directory このファイルの相対パスの起点になるフォルダ（帳票定義のファイルから。直下は空文字）
   * @param rootPath このファイルの body の、展開した後の場所
   * @param chain 外側から順の、展開の途中の共通部品のファイル
   * @param fieldSpecs このファイルで参照できる項目の仕様
   * @param texts このファイルの文言
   */
  private record OpenFile(
      String file,
      String directory,
      String rootPath,
      List<String> chain,
      Map<String, Object> fieldSpecs,
      Map<String, Object> texts,
      Collected collected) {}

  /** 読み込んだ共通部品か、使えない理由。 */
  private record Loaded(JsonObject part, List<PartUseCheck.Problem> problems) {

    static Loaded failed(String code, String key, String message) {
      return new Loaded(null, List.of(new PartUseCheck.Problem(code, key, message)));
    }
  }

  private final Function<String, Object> loadJson;
  /** 同じファイルを何度も使う帳票のために、1つの帳票の中では1回だけ読み込む。 */
  private final Map<String, Loaded> loadedFiles = new HashMap<>();
  private int count;

  private PartExpander(Function<String, Object> loadJson) {
    this.loadJson = loadJson;
  }

  /**
   * @param definition 形の検証を通った帳票定義
   * @param directory 帳票定義のファイルのフォルダ（loadJson に渡すパスの前に付ける。直下なら空文字）
   */
  static Result expand(JsonObject definition, String directory, Function<String, Object> loadJson) {
    Collected collected = Collected.of(definition);
    OpenFile form =
        new OpenFile(
            null,
            directory,
            BODY_PATH,
            List.of(),
            definition.object("inputs").entries("values"),
            definition.entries("texts"),
            collected);
    Map<String, Object> body = new PartExpander(loadJson).expandNode(definition.object("body"), BODY_PATH, form);
    JsonObject expanded =
        definition.with("formats", collected.formats()).with("texts", collected.texts()).with("body", body);
    return new Result(expanded, collected.parts(), collected.issues());
  }

  /** 相対パスのフォルダの部分。直下のファイルなら空文字。 */
  static String directoryOf(String reference) {
    String path = withoutDot(reference);
    int end = path.lastIndexOf('/');
    return end < 0 ? "" : path.substring(0, end);
  }

  private Map<String, Object> expandNode(JsonObject node, String path, OpenFile open) {
    if (PartTree.isUse(node)) {
      return expandUse(node, path, open);
    }
    if (!node.has("children")) {
      return node.asMap();
    }
    List<JsonObject> children = node.objects("children");
    List<Object> expanded = new ArrayList<>();
    for (int index = 0; index < children.size(); index++) {
      expanded.add(expandNode(children.get(index), path + "/children/" + index, open));
    }
    return node.with("children", expanded).asMap();
  }

  /** 使う場所を共通部品の中身にする。できなければ問題を残し、使う場所のまま返す。 */
  private Map<String, Object> expandUse(JsonObject use, String path, OpenFile open) {
    String file = join(open.directory(), use.string("file"));
    Loaded loaded = loadUsed(use, file, open);
    if (!loaded.problems().isEmpty() || loaded.part() == null) {
      for (PartUseCheck.Problem problem : loaded.problems()) {
        open.collected().issues().add(issueIn(open, use, problem.code(), path + "/" + problem.key(), problem.message()));
      }
      return use.asMap();
    }
    JsonObject part = loaded.part();
    List<String> chain = new ArrayList<>(open.chain());
    chain.add(file);
    Collected collected = Collected.of(part);
    OpenFile inner =
        new OpenFile(
            file, directoryOf(file), path, chain, part.entries("fields"), part.entries("texts"), collected);
    Map<String, Object> body = expandNode(part.object("body"), path, inner);
    addInner(open, use, path, resolved(use, part, file, path), collected);
    Map<String, Object> placed = new PartNames(use.string("id"), use.entries("fields")).rename(JsonObject.of(body));
    use.asMap().forEach((key, value) -> {
      if (IssueSource.KEYS_OF_USE.contains(key)) {
        placed.put(key, value);
      }
    });
    return placed;
  }

  private static ResolvedPart resolved(JsonObject use, JsonObject part, String file, String path) {
    return new ResolvedPart(
        use.string("id"), part.string("id"), part.integer("version", 1), part.string("title"), file, path, null);
  }

  /** 使う場所の共通部品を読み込み、組み込めることを確かめる。 */
  private Loaded loadUsed(JsonObject use, String file, OpenFile open) {
    count += 1;
    if (count > MAX_PARTS) {
      // 上限を超えた後の場所を1つずつ知らせると、同じ問題が並ぶので最初だけにする。
      return count == MAX_PARTS + 1
          ? Loaded.failed("part.too_many", "file", "共通部品が多すぎます（1つの帳票に " + MAX_PARTS + " 個まで）")
          : new Loaded(null, List.of());
    }
    int start = open.chain().indexOf(file);
    if (start >= 0) {
      List<String> cycle = new ArrayList<>(open.chain().subList(start, open.chain().size()));
      cycle.add(file);
      return Loaded.failed("part.cycle", "file", "共通部品が循環しています：" + String.join(" → ", cycle));
    }
    Loaded loaded = loadedFiles.get(file);
    if (loaded == null) {
      loaded = load(file);
      loadedFiles.put(file, loaded);
    }
    if (loaded.part() == null) {
      return loaded;
    }
    int version = loaded.part().integer("version", 1);
    int wanted = use.integer("version", 1);
    if (version != wanted) {
      return Loaded.failed(
          "part.version_mismatch",
          "version",
          "共通部品「" + file + "」の版は " + version + " で、指定した版 " + wanted + " と違います");
    }
    return new Loaded(loaded.part(), PartUseCheck.check(use, loaded.part(), open.fieldSpecs(), open.texts()));
  }

  private Loaded load(String file) {
    Object input;
    try {
      input = loadJson.apply(file);
    } catch (RuntimeException error) {
      return Loaded.failed("part.not_found", "file", "共通部品「" + file + "」を読み込めません：" + error.getMessage());
    }
    if (!PartValidator.isPart(input)) {
      return Loaded.failed("part.invalid", "file", "「" + file + "」は共通部品のファイル（kind が part）ではありません");
    }
    List<Issue> errors = PartValidator.validate(input).stream().filter(Issue::isError).toList();
    if (errors.isEmpty()) {
      return new Loaded(JsonObject.of(input), List.of());
    }
    Issue first = errors.getFirst();
    return Loaded.failed(
        "part.invalid",
        "file",
        "共通部品「" + file + "」にエラーが " + errors.size() + " 件あります（最初のエラー：" + first.code() + " "
            + (first.path().isEmpty() ? "/" : first.path()) + "）。先に共通部品を直してください");
  }

  /** 共通部品の中で集めた書式・文言・共通部品・問題を、使う側の名前にして加える。 */
  private static void addInner(OpenFile open, JsonObject use, String path, ResolvedPart own, Collected inner) {
    Collected collected = open.collected();
    addNames(open, use, path, "書式", inner.formats(), collected.formats());
    addNames(open, use, path, "文言", inner.texts(), collected.texts());
    collected.parts().add(own);
    for (ResolvedPart part : inner.parts()) {
      String parentId = part.parentId() == null ? own.id() : PartNames.join(own.id(), part.parentId());
      collected.parts().add(
          new ResolvedPart(
              PartNames.join(own.id(), part.id()), part.partId(), part.version(), part.title(), part.file(), part.path(), parentId));
    }
    for (Issue issue : inner.issues()) {
      collected.issues().add(issue.withComponentId(PartNames.join(own.id(), issue.componentId())));
    }
  }

  private static void addNames(
      OpenFile open, JsonObject use, String path, String label, Map<String, Object> inner, Map<String, Object> target) {
    inner.forEach(
        (innerName, value) -> {
          String name = PartNames.join(use.string("id"), innerName);
          if (target.containsKey(name)) {
            String message = "共通部品の" + label + "「" + name + "」が、ほかの名前と重複しています。id か名前を変えてください";
            open.collected().issues().add(issueIn(open, use, "part.duplicate_name", path + "/id", message));
          } else {
            target.put(name, value);
          }
        });
  }

  private static Issue issueIn(OpenFile open, JsonObject use, String code, String path, String message) {
    Issue issue = Issue.error(code, path, message).withComponentId(use.string("id"));
    return open.file() == null
        ? issue
        : issue.withSource(new IssueSource(open.file(), BODY_PATH + path.substring(open.rootPath().length())));
  }

  /** フォルダから相対パスをたどった先。どちらも上の階層（..）を含まないことは、形の検証で確かめてある。 */
  private static String join(String directory, String reference) {
    String path = withoutDot(reference);
    return directory.isEmpty() ? path : directory + "/" + path;
  }

  private static String withoutDot(String reference) {
    return reference.startsWith("./") ? reference.substring(2) : reference;
  }
}
