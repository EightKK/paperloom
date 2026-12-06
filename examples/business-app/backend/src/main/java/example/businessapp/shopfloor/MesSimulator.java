package example.businessapp.shopfloor;

import example.businessapp.shopfloor.MesData.InspectionPlan;
import example.businessapp.shopfloor.MesData.Item;
import example.businessapp.shopfloor.MesData.MaterialIssue;
import example.businessapp.shopfloor.MesData.MaterialRequirement;
import example.businessapp.shopfloor.MesData.Measurement;
import example.businessapp.shopfloor.MesData.Operation;
import example.businessapp.shopfloor.MesData.OperationProgress;
import example.businessapp.shopfloor.MesData.ProductionOrder;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 実績の模擬。作例には現場の端末がないので、ボタンや一定の間隔で実績を少しずつ進める。
 * 実際の業務では、ここが現場の端末からの着手・完了・測定値の記録になる。データは変更せず、新しいデータを返す。
 */
public final class MesSimulator {

  /** 1回で進める時間（分）。 */
  public static final int TICK_MINUTES = 20;

  private static final int SHIFT_START = 8 * 60 + 30;
  private static final int SHIFT_END = 17 * 60 + 30;
  private static final int MEASUREMENTS_PER_ITEM = 5;
  private static final DateTimeFormatter MINUTES = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
  private static final Map<String, String> OPERATORS = Map.of(
      "切断", "佐藤", "旋盤", "鈴木", "MC", "高橋", "仕上", "伊藤",
      "外注", "東北熱処理", "研削", "山本", "品質保証", "中村", "出荷", "小林");

  private MesSimulator() {}

  /**
   * YYYY-MM-DDTHH:mm に、就業時間（8:30〜17:30）の中で分を足す。終業を過ぎたら翌日の始業から。
   * 始業の前や終業の後の時刻からは、次の始業から数える（就業時間の外の時間を作業に数えない）。
   */
  public static String addWorkMinutes(String value, int minutes) {
    LocalDateTime start = LocalDateTime.parse(value, MINUTES);
    LocalDate date = start.toLocalDate();
    int startTime = start.getHour() * 60 + start.getMinute();
    if (startTime >= SHIFT_END) {
      date = date.plusDays(1);
      startTime = SHIFT_START;
    }
    int time = Math.max(startTime, SHIFT_START) + minutes;
    while (time > SHIFT_END) {
      time = SHIFT_START + (time - SHIFT_END);
      date = date.plusDays(1);
    }
    return date.atTime(time / 60, time % 60).format(MINUTES);
  }

  /** 指定した製造指図の実績を、TICK_MINUTES 分だけ進める。進められる指図がなければ、同じデータを返す。 */
  public static MesData advanceOrders(MesData mes, Collection<String> orderNos) {
    String clock = addWorkMinutes(mes.updatedAt(), TICK_MINUTES);
    boolean changed = false;
    List<ProductionOrder> orders = new ArrayList<>();
    for (ProductionOrder order : mes.orders()) {
      ProductionOrder next = orderNos.contains(order.orderNo()) ? stepOrder(mes, order, clock) : order;
      changed |= next != order;
      orders.add(next);
    }
    return changed ? new MesData(clock, mes.items(), List.copyOf(orders)) : mes;
  }

  /** 製造指図1件の実績を、clock の時刻まで1回分進める。すべての工程が完了していれば、そのまま返す。 */
  private static ProductionOrder stepOrder(MesData mes, ProductionOrder order, String clock) {
    Item item = mes.itemOf(order);
    Operation op = ShopfloorFormData.currentOperation(mes, order).orElse(null);
    if (op == null) {
      return order;
    }
    int input = inputQuantity(order, item.routing(), op);
    OperationProgress progress = nextProgress(order.progressOf(op.seq()), op, input, clock);
    double ratio = progress.isDone() ? 1 : orZero(progress.goodQty()) / (double) Math.max(input, 1);
    Map<String, OperationProgress> allProgress =
        new LinkedHashMap<>(order.progress() == null ? Map.of() : order.progress());
    allProgress.put(String.valueOf(op.seq()), progress);
    return new ProductionOrder(order.orderNo(), order.itemCode(), order.lotNo(), order.quantity(), order.customer(),
        order.customerPartNo(), order.priority(), order.plannedStart(), order.plannedEnd(), order.dueDate(),
        order.issuedOn(), order.issuedBy(), order.specialInstructions(), order.changeNotice(), allProgress,
        issueFirstMaterial(item, order, op), measure(order, item.inspections(), op, ratio));
  }

  /** 前の工程の良品数（最初の工程なら計画数）。この工程に入ってくる数。 */
  private static int inputQuantity(ProductionOrder order, List<Operation> routing, Operation op) {
    int index = routing.indexOf(op);
    if (index <= 0) {
      return order.quantity();
    }
    Integer good = order.progressOf(routing.get(index - 1).seq()).goodQty();
    return good == null ? order.quantity() : good;
  }

  private static OperationProgress nextProgress(OperationProgress progress, Operation op, int input, String clock) {
    if (!progress.isRunning()) {
      return new OperationProgress("RUNNING", clock, null, OPERATORS.getOrDefault(op.workCenter(), "担当者"), 0, 0);
    }
    int pieces = op.runMinPerPc() > 0 ? Math.max(1, (int) Math.floor(TICK_MINUTES / op.runMinPerPc())) : input;
    int ng = orZero(progress.ngQty());
    int good = Math.min(input - ng, orZero(progress.goodQty()) + pieces);
    boolean done = good + ng >= input;
    return new OperationProgress(done ? "DONE" : "RUNNING", progress.startedAt(), done ? clock : null,
        progress.operator(), good, ng);
  }

  /** 最初の工程に着手したら、主な材料を払い出す。 */
  private static Map<String, MaterialIssue> issueFirstMaterial(Item item, ProductionOrder order, Operation op) {
    Map<String, MaterialIssue> issues = order.materialIssues() == null ? Map.of() : order.materialIssues();
    if (op != item.routing().getFirst() || item.materials().isEmpty()) {
      return issues;
    }
    MaterialRequirement first = item.materials().getFirst();
    if (issues.containsKey(first.partNo())) {
      return issues;
    }
    Map<String, MaterialIssue> next = new LinkedHashMap<>(issues);
    next.put(first.partNo(), new MaterialIssue("MS-" + order.lotNo().substring(1),
        (int) Math.ceil(first.perUnit() * order.quantity())));
    return next;
  }

  private static Map<String, Measurement> measure(
      ProductionOrder order, List<InspectionPlan> plans, Operation op, double ratio) {
    Map<String, Measurement> measurements =
        new LinkedHashMap<>(order.measurements() == null ? Map.of() : order.measurements());
    for (InspectionPlan plan : plans) {
      if (plan.opSeq() == op.seq()) {
        measurements.put(plan.id(), measureOne(plan, measurements.get(plan.id()), ratio));
      }
    }
    return measurements;
  }

  private static Measurement measureOne(InspectionPlan plan, Measurement before, double ratio) {
    List<Double> values = new ArrayList<>(before == null || before.values() == null ? List.of() : before.values());
    boolean hasLimits = plan.lower() != null && plan.upper() != null;
    int wanted = hasLimits ? (int) Math.ceil(MEASUREMENTS_PER_ITEM * Math.min(ratio, 1)) : 0;
    while (values.size() < wanted) {
      values.add(plausibleValue(plan, values.size()));
    }
    boolean complete = ratio >= 1 || values.size() >= MEASUREMENTS_PER_ITEM;
    return new Measurement(List.copyOf(values), complete ? "合格" : null);
  }

  /** 規格の中ほどの、もっともらしい測定値。乱数は使わず、項目と回数から決める（結果を再現できるように）。 */
  static double plausibleValue(InspectionPlan plan, int index) {
    double lower = plan.lower();
    double upper = plan.upper();
    int digits = Math.max(decimalsOf(lower), decimalsOf(upper));
    if (upper - lower < Math.pow(10, -digits) * 10) {
      digits += 1;
    }
    int seed = (plan.id().charAt(plan.id().length() - 1) * 7 + index * 13) % 10;
    double scale = Math.pow(10, digits);
    return Math.round((lower + (upper - lower) * (0.3 + seed * 0.04)) * scale) / scale;
  }

  private static int decimalsOf(double value) {
    return Math.max(0, BigDecimal.valueOf(value).stripTrailingZeros().scale());
  }

  private static int orZero(Integer value) {
    return value == null ? 0 : value;
  }
}
