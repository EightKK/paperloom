package example.businessapp.shopfloor;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.validation.PaperloomValidator;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 印字データへの変換。帳票の見本（samples/data）の工程管理票と作業指示書のデータは、この変換の結果と同じにしておく
 * （見本は、画面とサーバの PDF を見比べる確認にも使う）。
 */
class ShopfloorFormDataTest {

  private static final Path FORMS = Path.of("../../../samples");
  private static final ObjectMapper JSON = new ObjectMapper();

  @Test
  void 見本のデータは変換の結果と同じ() throws Exception {
    MesData mes = MesData.load(Path.of("data/mes/orders.json"));
    MesData.ProductionOrder order = mes.order("MO-2612-0418");
    assertSame("data/process-traveler.json", List.of(ShopfloorFormData.traveler(mes, order)));
    assertSame("data/work-instruction.json", mes.itemOf(order).routing().stream()
        .map(op -> ShopfloorFormData.instruction(mes, order, op))
        .toList());
  }

  private static void assertSame(String fixture, List<FormData> records) throws Exception {
    JsonNode expected = JSON.readTree(FORMS.resolve(fixture).toFile());
    // 数の型（int と long など）の違いを除くため、一度 JSON の文字にしてから読み直して比べる。
    JsonNode actual = JSON.readTree(JSON.writeValueAsString(records));
    assertThat(actual).as(fixture).isEqualTo(expected);
  }

  @Test
  void すべての指図とすべての工程の印字データは帳票定義に合う() throws Exception {
    MesData mes = MesData.load(Path.of("data/mes/orders.json"));
    FormDefinition traveler = DefinitionLoader.load(FORMS.resolve("definitions/process-traveler-v2.json"));
    FormDefinition instruction = DefinitionLoader.load(FORMS.resolve("definitions/work-instruction-v1.json"));
    for (MesData.ProductionOrder order : mes.orders()) {
      assertThat(PaperloomValidator.validateRecords(traveler, List.of(ShopfloorFormData.traveler(mes, order))))
          .as(order.orderNo()).isEmpty();
      for (MesData.Operation op : mes.itemOf(order).routing()) {
        assertThat(PaperloomValidator.validateRecords(instruction,
            List.of(ShopfloorFormData.instruction(mes, order, op))))
            .as(order.orderNo() + " 工程 " + op.seq()).isEmpty();
      }
    }
  }
}
