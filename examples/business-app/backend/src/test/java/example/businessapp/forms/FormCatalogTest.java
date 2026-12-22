package example.businessapp.forms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import example.businessapp.AppProperties;
import example.businessapp.samples.SamplesController;
import example.businessapp.web.ApiErrors;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * 一覧（catalog.json）に書いた帳票の id・版と、帳票定義ファイルの中身が食い違うとき、
 * 別の帳票・版として黙って使わず、指定した値と実際の値を添えて断る。
 * 置き場は一時フォルダに作る（公開済みの帳票定義は書き換えない）。
 */
class FormCatalogTest {

  @TempDir Path forms;
  @TempDir Path work;

  private FormCatalog catalog;

  @BeforeEach
  void 一覧は第2版を公開版にし_ファイルの中身は別の帳票の第1版にする() throws IOException {
    Path source = Path.of("..", "..", "..", "samples", "definitions", "item-label-v1.json").toAbsolutePath().normalize();
    Files.writeString(forms.resolve("wrong.json"),
        Files.readString(source).replace("\"id\": \"itemLabel\"", "\"id\": \"wrongForm\""));
    Files.writeString(forms.resolve("catalog.json"), """
        { "forms": [ { "id": "itemLabel", "title": "現品票", "publishedVersion": 2,
            "versions": [ { "version": 2, "file": "wrong.json" } ] } ] }
        """);
    catalog = new FormCatalog(new AppProperties(forms.toString(), work.toString(), work.toString(), work.toString(), List.of()));
  }

  @Test
  void 公開版でも指定した版でも_中身が食い違えば指定した値と実際の値を添えて断る() {
    for (Integer version : new Integer[] {null, 2}) {
      assertThatThrownBy(() -> catalog.definition("itemLabel", version))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("「itemLabel」の第2版")
          .hasMessageContaining("wrong.json")
          .hasMessageContaining("「wrongForm」の第1版");
    }
  }

  @Test
  void 版だけが食い違う場合も断る() throws IOException {
    fixId();
    assertThatThrownBy(() -> catalog.definition("itemLabel", null))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("「itemLabel」の第2版")
        .hasMessageContaining("「itemLabel」の第1版");
  }

  @Test
  void 食い違いはAPIでは409にして_指定と実際の値を返す() throws Exception {
    MockMvc mvc = MockMvcBuilders.standaloneSetup(new SamplesController(catalog, null, null))
        .setControllerAdvice(new ApiErrors()).build();
    mvc.perform(get("/api/samples/pdf").param("form", "itemLabel").param("dataset", "x"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value(allOf(
            containsString("「itemLabel」の第2版"), containsString("「wrongForm」の第1版"))));
  }

  @Test
  void 一致していれば読める() throws IOException {
    fixId();
    Files.writeString(forms.resolve("catalog.json"), Files.readString(forms.resolve("catalog.json"))
        .replace("\"publishedVersion\": 2", "\"publishedVersion\": 1").replace("\"version\": 2", "\"version\": 1"));
    assertThat(catalog.definition("itemLabel", null).definition().id()).isEqualTo("itemLabel");
  }

  private void fixId() throws IOException {
    Path file = forms.resolve("wrong.json");
    Files.writeString(file, Files.readString(file).replace("\"id\": \"wrongForm\"", "\"id\": \"itemLabel\""));
  }
}
