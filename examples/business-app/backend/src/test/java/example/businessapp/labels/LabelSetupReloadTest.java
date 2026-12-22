package example.businessapp.labels;

import static org.assertj.core.api.Assertions.assertThat;

import example.businessapp.AppProperties;
import example.businessapp.forms.PdfRenderer;
import example.businessapp.labels.LabelSetupCheck.Problem;
import example.businessapp.labels.LabelsService.SetupView;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * マスタ（label-assignments.json）と派生項目（derived-items.json）に誤りがあるときの読み直し。誤りは問題の一覧に出し、
 * 前の設定のまま使い続ける。元のファイルを変えないよう、設定を一時フォルダに写して書き換える。
 */
class LabelSetupReloadTest {

  @TempDir Path directory;

  private Path config;
  private LabelsService labels;

  @BeforeEach
  void startWithValidSetup() throws IOException {
    config = Files.createDirectories(directory.resolve("data/labels"));
    for (String name : List.of("label-assignments.json", "derived-items.json")) {
      Files.copy(Path.of("data/labels").resolve(name), config.resolve(name));
    }
    AppProperties properties = new AppProperties("../../../samples", directory.resolve("data").toString(),
        "../../../fonts", directory.resolve("work").toString(), List.of());
    labels = new LabelsService(properties, new PdfRenderer(properties));
  }

  /** 設定のファイルの最初の from を to に替えて読み直す。 */
  private SetupView reloadWith(String file, String from, String to) throws IOException {
    Path path = config.resolve(file);
    String text = Files.readString(path);
    assertThat(text).contains(from);
    Files.writeString(path, text.substring(0, text.indexOf(from)) + to + text.substring(text.indexOf(from) + from.length()));
    return labels.reset();
  }

  private void assertRefused(SetupView view, String where, String... message) {
    assertThat(view.lastReloadRefused()).isTrue();
    assertThat(view.problems()).filteredOn(Problem::error).singleElement().satisfies(problem -> {
      assertThat(problem.where()).isEqualTo(where);
      assertThat(problem.message()).contains(message);
    });
    // 前の設定のまま発行できる。
    assertThat(labels.labels("S-26120501").labels()).isNotEmpty();
  }

  @Test
  void 日付にない書式を使う派生項目は_発行のときではなく読み直しで断る() throws IOException {
    SetupView view = reloadWith("derived-items.json", "{deliveryDate:yyyyMMdd}", "{deliveryDate:yyyyMMddHH}");
    assertRefused(view, "derived-items.json", "{deliveryDate:yyyyMMddHH} の書式が正しくありません");
  }

  @Test
  void マスタの日付の誤りは_行の番号を付けて問題の一覧に出す() throws IOException {
    SetupView view = reloadWith("label-assignments.json", "\"customer\":", "\"validFrom\": \"2026/04/01\", \"customer\":");
    assertRefused(view, "label-assignments.json", "1行目", "validFrom", "2026/04/01");
  }

  @Test
  void 閉じていないテンプレートは_項目の名前を付けて問題の一覧に出す() throws IOException {
    SetupView view = reloadWith("derived-items.json", "{packageNumber:000}", "{packageNumber:000");
    assertRefused(view, "derived-items.json", "packageKey", "閉じていません");
  }

  @Test
  void JSON_として読めないファイルも問題の一覧に出す() throws IOException {
    SetupView view = reloadWith("label-assignments.json", "\"assignments\": [", "\"assignments\": ");
    assertRefused(view, "label-assignments.json", "JSON として読めません");
  }
}
