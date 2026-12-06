package example.businessapp.shopfloor;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 実績の模擬：就業時間の数え方と、最後まで進めたときの実績・測定値。 */
class MesSimulatorTest {

  private static final Path ORDERS = Path.of("data/mes/orders.json");

  @Test
  void 就業時間を過ぎたら翌日の始業から数える() {
    assertThat(MesSimulator.addWorkMinutes("2026-12-05T17:20", 20)).isEqualTo("2026-12-06T08:40");
    assertThat(MesSimulator.addWorkMinutes("2026-12-31T17:30", 30)).isEqualTo("2027-01-01T09:00");
    assertThat(MesSimulator.addWorkMinutes("2026-12-05T07:00", 20)).isEqualTo("2026-12-05T08:50");
  }

  @Test
  void 終業の後の時刻から進めるときは翌日の始業から数える() {
    // 終業の後の時間（17:30〜24:00）を就業時間として数えない。
    assertThat(MesSimulator.addWorkMinutes("2026-12-05T18:00", 20)).isEqualTo("2026-12-06T08:50");
    assertThat(MesSimulator.addWorkMinutes("2026-12-05T23:00", 20)).isEqualTo("2026-12-06T08:50");
    assertThat(MesSimulator.addWorkMinutes("2026-12-31T19:45", 30)).isEqualTo("2027-01-01T09:00");
    assertThat(MesSimulator.addWorkMinutes("2026-12-05T17:30", 20)).isEqualTo("2026-12-06T08:50");
    assertThat(MesSimulator.addWorkMinutes("2026-12-05T17:10", 20)).isEqualTo("2026-12-05T17:30");
  }

  @Test
  void 進め続けるとすべての工程が完了し測定値は規格に入る() throws Exception {
    MesData mes = MesData.load(ORDERS);
    String orderNo = "MO-2612-0425";
    for (int tick = 0; tick < 2000; tick++) {
      MesData next = MesSimulator.advanceOrders(mes, List.of(orderNo));
      if (next == mes) {
        break;
      }
      mes = next;
    }
    MesData.ProductionOrder order = mes.order(orderNo);
    assertThat(ShopfloorFormData.orderStatusOf(mes, order)).isEqualTo("DONE");
    assertThat(ShopfloorFormData.currentOperation(mes, order)).isEmpty();
    assertThat(order.issueOf("MAT-S45C-40")).isNotNull();
    for (MesData.InspectionPlan plan : mes.itemOf(order).inspections()) {
      MesData.Measurement measurement = order.measurementOf(plan.id());
      assertThat(measurement.judgment()).as(plan.item()).isEqualTo("合格");
      for (double value : measurement.values()) {
        assertThat(value).as(plan.item()).isBetween(plan.lower(), plan.upper());
      }
    }
  }

  @Test
  void 進める指図がなければ同じデータを返す() throws Exception {
    MesData mes = MesData.load(ORDERS);
    assertThat(MesSimulator.advanceOrders(mes, List.of())).isSameAs(mes);
  }
}
