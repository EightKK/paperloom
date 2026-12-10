package example.businessapp.forms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import example.businessapp.AppProperties;
import example.businessapp.web.StatusController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * サーバで PDF を作れるかの判断。書体のフォルダがあるだけ（足りない書体がある、取得の途中で切れたファイルが
 * ある）では作れるとは言わない。書体が足りないときの失敗を覚えたままにせず、そろえたら起動し直さずに作れる。
 */
class PdfRendererTest {

  /** packages/pdfbox/scripts/download-fonts.sh が取得する書体のファイル。 */
  private static final List<String> FONT_FILES = List.of(
      "BIZUDGothic-Regular.ttf", "BIZUDGothic-Bold.ttf", "BIZUDMincho-Regular.ttf", "BIZUDMincho-Bold.ttf",
      "BIZUDPGothic-Regular.ttf", "BIZUDPGothic-Bold.ttf", "BIZUDPMincho-Regular.ttf", "BIZUDPMincho-Bold.ttf",
      "ZenOldMincho-Regular.ttf", "ZenOldMincho-Bold.ttf", "ZenMaruGothic-Regular.ttf", "ZenMaruGothic-Bold.ttf");

  @TempDir Path fonts;
  @TempDir Path work;

  private PdfRenderer renderer() {
    return new PdfRenderer(new AppProperties("../forms", "data", fonts.toString(), work.toString(), Map.of()));
  }

  /**
   * 表が1つだけの、TTF の形をしたバイト列。先頭の表の一覧（版、表の数、表ごとの名前・検査値・位置・長さ）と、
   * 表の中身 4 バイト。描画には使わないので、表の中身は確かめない。
   */
  private static final byte[] MINIMAL_FONT = {
    0, 1, 0, 0, 0, 1, 0, 16, 0, 0, 0, 0,
    'h', 'e', 'a', 'd', 0, 0, 0, 0, 0, 0, 0, 28, 0, 0, 0, 4,
    1, 2, 3, 4,
  };

  /** 書体のファイルを置く。 */
  private void placeFonts(List<String> names) throws IOException {
    for (String name : names) {
      Files.write(fonts.resolve(name), MINIMAL_FONT);
    }
  }

  @Test
  void 書体のフォルダが空なら作れないと知らせる() {
    StatusController.Status status = new StatusController(renderer()).status();
    assertThat(status.pdf()).isFalse();
    assertThat(status.message()).contains("BIZUDGothic-Regular.ttf");
  }

  @Test
  void 足りない書体があれば作れないと知らせる() throws IOException {
    placeFonts(FONT_FILES.subList(0, FONT_FILES.size() - 1));
    PdfRenderer renderer = renderer();
    StatusController.Status status = new StatusController(renderer).status();
    assertThat(status.pdf()).isFalse();
    assertThat(status.message()).contains("ZenMaruGothic-Bold.ttf");
    assertThatThrownBy(renderer::get).isInstanceOf(PdfRenderer.PdfUnavailableException.class)
        .hasMessageContaining("ZenMaruGothic-Bold.ttf");
  }

  @Test
  void 取得に失敗した空のファイルや途中で切れたファイルは書体として数えない() throws IOException {
    placeFonts(FONT_FILES);
    Files.write(fonts.resolve("BIZUDMincho-Bold.ttf"), new byte[0]);
    Files.write(fonts.resolve("ZenOldMincho-Regular.ttf"), Arrays.copyOf(MINIMAL_FONT, MINIMAL_FONT.length - 1));
    StatusController.Status status = new StatusController(renderer()).status();
    assertThat(status.pdf()).isFalse();
    assertThat(status.message()).contains("BIZUDMincho-Bold.ttf").contains("ZenOldMincho-Regular.ttf");
  }

  @Test
  void 書体が足りないときの失敗を覚えず_そろえたら作れる() throws IOException {
    placeFonts(List.of("BIZUDGothic-Regular.ttf"));
    PdfRenderer renderer = renderer();
    assertThatThrownBy(renderer::get).isInstanceOf(PdfRenderer.PdfUnavailableException.class);
    placeFonts(FONT_FILES);
    assertThat(new StatusController(renderer).status().pdf()).isTrue();
    assertThat(renderer.get()).isNotNull();
  }
}
