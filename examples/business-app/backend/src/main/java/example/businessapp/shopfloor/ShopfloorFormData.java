package example.businessapp.shopfloor;

import dev.paperloom.pdf.definition.FormData;
import example.businessapp.shopfloor.MesData.Item;
import example.businessapp.shopfloor.MesData.Measurement;
import example.businessapp.shopfloor.MesData.Operation;
import example.businessapp.shopfloor.MesData.ProductionOrder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 製造指図と実績（業務の形）を、帳票の印字データ（{@link FormData}）に変える入口と、両方の帳票で使う変換。
 * 帳票ごとの変換は {@link TravelerFormData}（工程管理票）と {@link InstructionFormData}（作業指示書）。
 * 帳票定義の項目名に合わせるのはこの3つのクラスだけ。帳票の見た目は帳票定義（JSON）が決める。
 */
public final class ShopfloorFormData {

  private static final Pattern DATE_TIME = Pattern.compile("^\\d{4}-(\\d{2})-(\\d{2})T(\\d{2}:\\d{2})");

  private ShopfloorFormData() {}

  /** 工程の QR の中身。現場の端末で読み取り、着手・完了の記録や作業指示書の印刷に使う。 */
  public static String scanCodeOf(ProductionOrder order, int seq) {
    return "OP:" + order.orderNo() + ":" + seq;
  }

  /** 2026-12-05T08:30 を 12/5 08:30 にする。帳票の欄が狭いので年は省く。 */
  static String shortDateTime(String value) {
    if (value == null) {
      return null;
    }
    Matcher matcher = DATE_TIME.matcher(value);
    if (!matcher.find()) {
      return value;
    }
    return Integer.parseInt(matcher.group(1)) + "/" + Integer.parseInt(matcher.group(2)) + " " + matcher.group(3);
  }

  /** 2026-12-05T10:42 を 2026/12/05 10:42 にする。 */
  static String fullDateTime(String value) {
    return value.replaceFirst("^(\\d{4})-(\\d{2})-(\\d{2})T", "$1/$2/$3 ");
  }

  /** 小数を digits 桁に丸める。整数になれば Long にする（帳票に 6.0 ではなく 6 と出すため）。 */
  static Number round(double value, int digits) {
    double scale = Math.pow(10, digits);
    double rounded = Math.round(value * scale) / scale;
    return rounded == Math.rint(rounded) ? (Number) Math.round(rounded) : (Number) rounded;
  }

  /** 工程管理票の印字データ。 */
  public static FormData traveler(MesData mes, ProductionOrder order) {
    return TravelerFormData.of(mes, order);
  }

  /** 作業指示書（工程1つ分）の印字データ。 */
  public static FormData instruction(MesData mes, ProductionOrder order, Operation op) {
    return InstructionFormData.of(mes, order, op);
  }

  /** 工程管理票と作業指示書に共通の、指図と品目の値。 */
  static Map<String, Object> orderValues(Item item, ProductionOrder order) {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("orderNo", order.orderNo());
    values.put("itemCode", item.itemCode());
    values.put("itemName", item.itemName());
    values.put("drawingNo", item.drawingNo());
    values.put("drawingRevision", item.drawingRevision());
    values.put("lotNo", order.lotNo());
    values.put("quantity", order.quantity());
    values.put("unit", item.unit());
    values.put("specialInstructions", order.specialInstructions());
    return values;
  }

  /** 測定値を n1, n2, … に入れ、判定を judgment に入れる。値がない欄は null（手書きの欄になる）。 */
  static void putMeasurements(Map<String, Object> row, Measurement measurement, int count) {
    List<Double> values = measurement == null || measurement.values() == null ? List.of() : measurement.values();
    for (int index = 0; index < count; index++) {
      row.put("n" + (index + 1), index < values.size() ? values.get(index) : null);
    }
    row.put("judgment", measurement == null ? null : measurement.judgment());
  }
}
