package example.businessapp.printing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.paperloom.print.PrintProtocol;
import example.businessapp.AppProperties;
import example.businessapp.AppProperties.PrinterSetting;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** プリンタの設定（business-app.printers[番号].name と .uri）の確かめ方。 */
class PrintersTest {

  private static AppProperties withPrinters(List<PrinterSetting> printers) {
    return new AppProperties("../../../samples", "data", "../../../fonts", "work", printers);
  }

  private static AppProperties withPrinter(String name, String uri) {
    return withPrinters(List.of(new PrinterSetting(name, uri)));
  }

  @Test
  void 設定がなければプリンタはない() {
    AppProperties properties = withPrinters(null);
    assertThat(properties.printers()).isEmpty();
    assertThat(new Printers(properties).names()).isEmpty();
  }

  @Test
  void 名前は設定を書いた順によらず名前の順に並べる() {
    AppProperties properties = withPrinters(List.of(
        new PrinterSetting("office", "ipp://192.0.2.20/ipp/print"),
        new PrinterSetting("label", "socket://192.0.2.30"),
        new PrinterSetting("line", "lpd://192.0.2.40/queue")));
    assertThatThrownBy(() -> properties.printers().add(new PrinterSetting("other", "socket://192.0.2.50")))
        .isInstanceOf(UnsupportedOperationException.class);

    Printers printers = new Printers(properties);
    assertThat(printers.names()).containsExactly("label", "line", "office");
    assertThat(printers.get("office").address().protocol()).isEqualTo(PrintProtocol.IPP);
    assertThat(printers.get("label").address().protocol()).isEqualTo(PrintProtocol.RAW);
    assertThat(printers.get("line").address().protocol()).isEqualTo(PrintProtocol.LPR);
  }

  @Test
  void 大文字と小文字だけが違う名前は別のプリンタ() {
    Printers printers = new Printers(withPrinters(List.of(
        new PrinterSetting("label", "socket://192.0.2.30"), new PrinterSetting("LABEL", "socket://192.0.2.31"))));
    assertThat(printers.names()).containsExactly("LABEL", "label");
    assertThat(printers.get("label").address().host()).isEqualTo("192.0.2.30");
    assertThat(printers.get("LABEL").address().host()).isEqualTo("192.0.2.31");
  }

  @Test
  void 設定していない名前は見つからない() {
    Printers printers = new Printers(withPrinter("label", "socket://192.0.2.30"));
    assertThatThrownBy(() -> printers.get("office"))
        .isInstanceOf(NoSuchElementException.class)
        .hasMessageContaining("プリンタ office は設定されていません");
  }

  @Test
  void URI_の誤りは設定の番号とライブラリの説明を添えて起動を止める() {
    assertThatThrownBy(() -> new Printers(withPrinter("office", "http://192.0.2.20/ipp/print")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("business-app.printers[0].uri")
        .hasMessageContaining("プリンタの URI が誤っています：http://192.0.2.20/ipp/print")
        .hasMessageContaining("送り方は ipp・ipps・socket・lpd のどれかです");
  }

  @Test
  void URI_がなければ起動を止める() {
    assertThatThrownBy(() -> new Printers(withPrinter("office", null)))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("business-app.printers[0].uri");
    assertThatThrownBy(() -> new Printers(withPrinter("office", " ")))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("business-app.printers[0].uri");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", " label", "label ", "la\tbel", "label\n", "la\u0000bel"})
  void 名前が空か_前後の空白や制御文字があれば起動を止める(String name) {
    assertThatThrownBy(() -> new Printers(withPrinter(name, "socket://192.0.2.30")))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("business-app.printers[0].name");
  }

  @ParameterizedTest
  @ValueSource(strings = {"1F/mfp", "1F\\mfp"})
  void 名前に斜線があれば起動を止める(String name) {
    assertThatThrownBy(() -> new Printers(withPrinter(name, "socket://192.0.2.30")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("business-app.printers[0].name")
        .hasMessageContaining("/ か \\");
  }

  @Test
  void 名前がなければ起動を止める() {
    List<PrinterSetting> settings = new ArrayList<>();
    settings.add(new PrinterSetting("label", "socket://192.0.2.30"));
    settings.add(new PrinterSetting(null, "socket://192.0.2.31"));
    assertThatThrownBy(() -> new Printers(withPrinters(settings)))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("business-app.printers[1].name");
    // 番号だけを書いて中身を書かなかった要素（null）も同じ。
    settings.set(1, null);
    assertThatThrownBy(() -> new Printers(withPrinters(settings)))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("business-app.printers[1].name");
  }

  @Test
  void 名前は_64_文字まで() {
    String longest = "あ".repeat(Printers.MAX_NAME_LENGTH);
    assertThat(new Printers(withPrinter(longest, "socket://192.0.2.30")).names()).containsExactly(longest);
    assertThatThrownBy(() -> new Printers(withPrinter(longest + "あ", "socket://192.0.2.30")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("business-app.printers[0].name")
        .hasMessageContaining("64 文字まで");
  }

  @Test
  void 同じ名前が2つあれば両方の番号を添えて起動を止める() {
    assertThatThrownBy(() -> new Printers(withPrinters(List.of(
        new PrinterSetting("label", "socket://192.0.2.30"),
        new PrinterSetting("office", "ipp://192.0.2.20/ipp/print"),
        new PrinterSetting("label", "socket://192.0.2.31")))))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("business-app.printers[2].name")
        .hasMessageContaining("business-app.printers[0].name");
  }
}
