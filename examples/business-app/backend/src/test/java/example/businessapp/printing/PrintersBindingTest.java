package example.businessapp.printing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import example.businessapp.AppProperties;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/**
 * プリンタの設定を、Spring が設定ファイルを読むときと同じ結び付け（Binder）を通して読む。
 *
 * <p>名前を設定の名前（business-app.printers.名前=URI）に書いていたときは、緩い結び付けで「事務所」が消え、
 * 「2階_複合機」が「2_」になり、label と LABEL が同じ送り先になっていた。名前を値に書けば、書いたとおりに届くこと。
 */
class PrintersBindingTest {

  private static Printers bind(Map<String, String> printers) {
    Map<String, String> source = new LinkedHashMap<>();
    source.put("business-app.forms-dir", "../../../samples");
    source.put("business-app.data-dir", "data");
    source.put("business-app.fonts-dir", "fonts");
    source.put("business-app.work-dir", "work");
    printers.forEach((key, value) -> source.put("business-app.printers" + key, value));
    AppProperties properties =
        new Binder(new MapConfigurationPropertySource(source)).bind("business-app", AppProperties.class).get();
    return new Printers(properties);
  }

  @Test
  void 日本語や記号や大文字小文字の違う名前も書いたとおりに届く() {
    Map<String, String> printers = new LinkedHashMap<>();
    printers.put("[0].name", "事務所");
    printers.put("[0].uri", "socket://192.0.2.10");
    printers.put("[1].name", "2階_複合機");
    printers.put("[1].uri", "ipp://192.0.2.11/ipp/print");
    printers.put("[2].name", "label");
    printers.put("[2].uri", "socket://192.0.2.12");
    printers.put("[3].name", "LABEL");
    printers.put("[3].uri", "socket://192.0.2.13");
    printers.put("[4].name", "事務室");
    printers.put("[4].uri", "socket://192.0.2.14");

    Printers bound = bind(printers);

    assertThat(bound.names()).containsExactly("2階_複合機", "LABEL", "label", "事務室", "事務所");
    assertThat(bound.get("事務所").address().host()).isEqualTo("192.0.2.10");
    assertThat(bound.get("事務室").address().host()).isEqualTo("192.0.2.14");
    assertThat(bound.get("label").address().host()).isEqualTo("192.0.2.12");
    assertThat(bound.get("LABEL").address().host()).isEqualTo("192.0.2.13");
  }

  @Test
  void 同じ名前が2つあれば起動を止める() {
    Map<String, String> printers = new LinkedHashMap<>();
    printers.put("[0].name", "label");
    printers.put("[0].uri", "socket://192.0.2.12");
    printers.put("[1].name", "label");
    printers.put("[1].uri", "socket://192.0.2.13");
    assertThatThrownBy(() -> bind(printers))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("business-app.printers[1].name");
  }

  @Test
  void 名前が空なら起動を止める() {
    Map<String, String> printers = new LinkedHashMap<>();
    printers.put("[0].name", " ");
    printers.put("[0].uri", "socket://192.0.2.12");
    assertThatThrownBy(() -> bind(printers))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("business-app.printers[0].name");
    printers.remove("[0].name");
    assertThatThrownBy(() -> bind(printers))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("business-app.printers[0].name");
  }
}
