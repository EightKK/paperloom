package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.FontLibrary;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 作例の一覧（catalog.json）のすべての版と試し刷りのデータを、Java で描いても描けない部品がない（ブラウザの
 * print-check が描画の診断のエラーで失敗にするのと同じ）。描けない部品を誤って知らせていないことも確かめる。
 * 書体のフォルダ（PAPERLOOM_FONTS）があるときだけ動かす。
 */
class SampleRenderIssuesTest {

  /** 書体の読み込みは重いので、すべての作例で同じものを使う。 */
  private static PaperloomPdf renderer;

  @BeforeAll
  static void setUp() {
    Path fonts = TestPaths.fonts();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    renderer = PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assetDirectory(TestPaths.samples()).build();
  }

  /**
   * 公開済みの版に残る、分かっている問題（ファイル名と、code・場所）。公開済みの版は書き換えないので、直した次の版を作ったうえで
   * ここに書く。書いた問題がちょうどそのとおりに出ることを確かめるので、ほかの問題は見逃さない。
   */
  private static final Map<String, List<String>> KNOWN_ISSUES =
      // 「⚠ 安全・品質の注意」の ⚠ は、どの書体にもない。work-order-v2 で ▲ に替えた。
      Map.of("work-order-v1.json", List.of("render.missing_glyph /body/children/36"));

  static Stream<Arguments> samples() {
    Path forms = TestPaths.samples();
    JsonObject catalog = JsonObject.of(Json.read(forms.resolve("catalog.json")));
    List<Arguments> samples = new ArrayList<>();
    for (JsonObject form : catalog.objects("forms")) {
      for (JsonObject version : form.objects("versions")) {
        for (JsonObject dataset : form.objects("datasets")) {
          String name = form.string("id") + "-v" + version.integer("version", 1) + "-" + dataset.string("id");
          samples.add(
              Arguments.of(
                  Named.of(name, forms.resolve(version.string("file"))), forms.resolve(dataset.string("file"))));
        }
      }
    }
    return samples.stream();
  }

  @ParameterizedTest
  @MethodSource("samples")
  void 描けない部品がない(Path definition, Path data) {
    List<RenderIssue> issues = new ArrayList<>();
    renderer.render(
        DefinitionLoader.load(definition),
        FormData.listFromFile(data),
        RenderOptions.builder().onRenderIssue(issues::add).build());
    assertEquals(
        KNOWN_ISSUES.getOrDefault(definition.getFileName().toString(), List.of()),
        issues.stream().map(issue -> issue.issue().code() + " " + issue.issue().path()).toList(),
        issues.toString());
  }
}
