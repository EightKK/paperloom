package example.businessapp.printing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.paperloom.print.PrintProtocol;
import example.businessapp.AppProperties;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;

/** プリンタの設定（business-app.printers.名前=URI）の読み方。 */
class PrintersTest {

  private static AppProperties withPrinters(Map<String, String> printers) {
    return new AppProperties("../forms", "data", "../../../fonts", "work", printers);
  }

  @Test
  void 設定がなければプリンタはない() {
    AppProperties properties = withPrinters(null);
    assertThat(properties.printers()).isEmpty();
    assertThat(new Printers(properties).names()).isEmpty();
  }

  @Test
  void 名前は設定を読んだ順によらず名前の順に並べ_書き換えられない() {
    Map<String, String> configured = new LinkedHashMap<>();
    configured.put("office", "ipp://192.0.2.20/ipp/print");
    configured.put("label", "socket://192.0.2.30");
    configured.put("line", "lpd://192.0.2.40/queue");
    AppProperties properties = withPrinters(configured);
    assertThat(properties.printers().keySet()).containsExactly("label", "line", "office");
    assertThatThrownBy(() -> properties.printers().put("other", "socket://192.0.2.50"))
        .isInstanceOf(UnsupportedOperationException.class);

    Printers printers = new Printers(properties);
    assertThat(printers.names()).containsExactly("label", "line", "office");
    assertThat(printers.get("office").address().protocol()).isEqualTo(PrintProtocol.IPP);
    assertThat(printers.get("label").address().protocol()).isEqualTo(PrintProtocol.RAW);
    assertThat(printers.get("line").address().protocol()).isEqualTo(PrintProtocol.LPR);
  }

  @Test
  void 設定していない名前は見つからない() {
    Printers printers = new Printers(withPrinters(Map.of("label", "socket://192.0.2.30")));
    assertThatThrownBy(() -> printers.get("office"))
        .isInstanceOf(NoSuchElementException.class)
        .hasMessageContaining("プリンタ office は設定されていません");
  }

  @Test
  void URI_の誤りは設定の名前とライブラリの説明を添えて起動を止める() {
    AppProperties properties = withPrinters(Map.of("office", "http://192.0.2.20/ipp/print"));
    assertThatThrownBy(() -> new Printers(properties))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("business-app.printers.office")
        .hasMessageContaining("プリンタの URI が誤っています：http://192.0.2.20/ipp/print")
        .hasMessageContaining("送り方は ipp・ipps・socket・lpd のどれかです");
  }
}
