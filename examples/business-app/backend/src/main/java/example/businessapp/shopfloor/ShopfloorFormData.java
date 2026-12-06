package example.businessapp.shopfloor;

import dev.paperloom.pdf.definition.FormData;
import example.businessapp.shopfloor.MesData.InspectionPlan;
import example.businessapp.shopfloor.MesData.Item;
import example.businessapp.shopfloor.MesData.MaterialIssue;
import example.businessapp.shopfloor.MesData.MaterialRequirement;
import example.businessapp.shopfloor.MesData.Measurement;
import example.businessapp.shopfloor.MesData.Operation;
import example.businessapp.shopfloor.MesData.OperationProgress;
import example.businessapp.shopfloor.MesData.ProductionOrder;
import example.businessapp.shopfloor.MesData.Step;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 製造指図と実績（業務の形）を、帳票の印字データ（{@link FormData}）に変える。
 * 帳票定義の項目名に合わせるのはこのクラスだけ。帳票の見た目は帳票定義（JSON）が決める。
 */
public final class ShopfloorFormData {

  private static final Pattern DATE_TIME = Pattern.compile("^\\d{4}-(\\d{2})-(\\d{2})T(\\d{2}:\\d{2})");
  private static final Map<String, String> PPE_FIELDS =
      Map.of("glasses", "ppeGlasses", "gloves", "ppeGloves", "earplugs", "ppeEarplugs", "shoes", "ppeShoes");

  private ShopfloorFormData() {}

  /** 工程の QR の中身。現場の端末で読み取り、着手・完了の記録や作業指示書の印刷に使う。 */
  public static String scanCodeOf(ProductionOrder order, int seq) {
    return "OP:" + order.orderNo() + ":" + seq;
  }

  /** 作業中の工程。なければ、まだ終わっていない最初の工程。すべて完了なら空。 */
  public static Optional<Operation> currentOperation(MesData mes, ProductionOrder order) {
    List<Operation> routing = mes.itemOf(order).routing();
    return routing.stream()
        .filter(op -> order.progressOf(op.seq()).isRunning())
        .findFirst()
        .or(() -> routing.stream().filter(op -> !order.progressOf(op.seq()).isDone()).findFirst());
  }

  /** 指図の状態（PLANNED・RUNNING・DONE）。 */
  public static String orderStatusOf(MesData mes, ProductionOrder order) {
    List<OperationProgress> all = mes.itemOf(order).routing().stream().map(op -> order.progressOf(op.seq())).toList();
    if (all.stream().allMatch(OperationProgress::isDone)) {
      return "DONE";
    }
    return all.stream().anyMatch(progress -> !"PLANNED".equals(progress.status())) ? "RUNNING" : "PLANNED";
  }

  public static int completedCountOf(MesData mes, ProductionOrder order) {
    return (int) mes.itemOf(order).routing().stream().filter(op -> order.progressOf(op.seq()).isDone()).count();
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

  // ---- 工程管理票 ----

  /** 工程管理票の印字データ。 */
  public static FormData traveler(MesData mes, ProductionOrder order) {
    Item item = mes.itemOf(order);
    Map<String, Object> values = orderValues(item, order);
    values.put("material", item.material());
    values.put("customer", order.customer());
    values.put("customerPartNo", order.customerPartNo());
    values.put("plannedStart", order.plannedStart());
    values.put("plannedEnd", order.plannedEnd());
    values.put("dueDate", order.dueDate());
    values.put("priority", order.priority());
    values.put("issuedOn", order.issuedOn());
    values.put("issuedBy", order.issuedBy());
    values.put("changeNotice", order.changeNotice());
    values.put("orderStatus", orderStatusOf(mes, order));
    values.put("completedOps", completedCountOf(mes, order));
    values.put("currentOp", currentOperation(mes, order).map(op -> op.seq() + "　" + op.name()).orElse("全工程 完了"));
    values.put("goodQty", latestGoodQty(item, order));
    values.put("defectQty", item.routing().stream().mapToInt(op -> orZero(order.progressOf(op.seq()).ngQty())).sum());
    values.put("updatedAt", fullDateTime(mes.updatedAt()));

    Map<String, List<Map<String, Object>>> lists = new LinkedHashMap<>();
    lists.put("operations", item.routing().stream().map(op -> operationRow(order, op)).toList());
    lists.put("materials", materialRows(item, order));
    lists.put("inspections", item.inspections().stream().map(plan -> inspectionRow(order, plan)).toList());
    return new FormData(values, lists);
  }

  private static Map<String, Object> orderValues(Item item, ProductionOrder order) {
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

  private static Map<String, Object> operationRow(ProductionOrder order, Operation op) {
    OperationProgress progress = order.progressOf(op.seq());
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("seq", op.seq());
    row.put("name", op.name());
    row.put("workCenter", op.workCenter());
    row.put("machine", op.machine());
    row.put("setupMin", op.setupMin());
    row.put("runMin", round(op.runMinPerPc(), 2));
    row.put("stdHours", round((op.setupMin() + op.runMinPerPc() * order.quantity()) / 60, 1));
    row.put("status", progress.status());
    row.put("startedAt", shortDateTime(progress.startedAt()));
    row.put("finishedAt", shortDateTime(progress.finishedAt()));
    row.put("operator", progress.operator());
    row.put("goodQty", progress.goodQty());
    row.put("ngQty", progress.ngQty());
    row.put("scanCode", scanCodeOf(order, op.seq()));
    return row;
  }

  private static List<Map<String, Object>> materialRows(Item item, ProductionOrder order) {
    List<Map<String, Object>> rows = new ArrayList<>();
    for (MaterialRequirement material : item.materials()) {
      MaterialIssue issue = order.issueOf(material.partNo());
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("no", rows.size() + 1);
      row.put("kind", material.kind());
      row.put("partNo", material.partNo());
      row.put("partName", material.partName());
      row.put("requiredQty", round(material.perUnit() * order.quantity(), 2));
      row.put("unit", material.unit());
      row.put("issuedLot", issue == null ? null : issue.lot());
      row.put("issuedQty", issue == null ? null : issue.qty());
      rows.add(row);
    }
    return rows;
  }

  private static Map<String, Object> inspectionRow(ProductionOrder order, InspectionPlan plan) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("opSeq", plan.opSeq());
    row.put("item", plan.item());
    row.put("spec", plan.spec());
    row.put("lower", plan.lower());
    row.put("upper", plan.upper());
    row.put("unit", plan.unit());
    row.put("instrument", plan.instrument());
    row.put("frequency", plan.frequency());
    putMeasurements(row, order.measurementOf(plan.id()), 5);
    return row;
  }

  /** 測定値を n1, n2, … に入れ、判定を judgment に入れる。値がない欄は null（手書きの欄になる）。 */
  private static void putMeasurements(Map<String, Object> row, Measurement measurement, int count) {
    List<Double> values = measurement == null || measurement.values() == null ? List.of() : measurement.values();
    for (int index = 0; index < count; index++) {
      row.put("n" + (index + 1), index < values.size() ? values.get(index) : null);
    }
    row.put("judgment", measurement == null ? null : measurement.judgment());
  }

  /** 直近の工程（作業中か、最後に完了した工程）の良品数。 */
  private static Integer latestGoodQty(Item item, ProductionOrder order) {
    Integer latest = null;
    for (Operation op : item.routing()) {
      Integer good = order.progressOf(op.seq()).goodQty();
      if (good != null) {
        latest = good;
      }
    }
    return latest;
  }

  private static int orZero(Integer value) {
    return value == null ? 0 : value;
  }

  // ---- 作業指示書 ----

  /** 作業指示書（工程1つ分）の印字データ。 */
  public static FormData instruction(MesData mes, ProductionOrder order, Operation op) {
    Item item = mes.itemOf(order);
    MesData.Instruction instruction = op.instruction();
    Map<String, Object> values = orderValues(item, order);
    values.put("docNo", instruction.docNo());
    values.put("revision", instruction.revision());
    values.put("revisedOn", instruction.revisedOn());
    values.put("author", instruction.author());
    values.put("checker", instruction.checker());
    values.put("approver", instruction.approver());
    values.put("opSeq", op.seq());
    values.put("opName", op.name());
    values.put("workCenter", op.workCenter());
    values.put("machine", op.machine());
    values.put("program", op.program());
    values.put("setupMin", op.setupMin());
    values.put("runMinPerPc", round(op.runMinPerPc(), 2));
    values.put("opStatus", order.progressOf(op.seq()).status());
    values.put("figure", op.figure());
    PPE_FIELDS.forEach((kind, field) -> values.put(field, instruction.ppe().contains(kind) ? "yes" : "no"));
    values.put("hazard", instruction.hazard());
    values.put("scanCode", scanCodeOf(order, op.seq()));

    Map<String, List<Map<String, Object>>> lists = new LinkedHashMap<>();
    lists.put("steps", stepRows(instruction.steps()));
    lists.put("checks", item.inspections().stream()
        .filter(plan -> plan.opSeq() == op.seq())
        .map(plan -> checkRow(order, plan))
        .toList());
    lists.put("tools", instruction.tools().stream().map(tool -> {
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("kind", tool.kind());
      row.put("code", tool.code());
      row.put("name", tool.name());
      row.put("note", tool.note());
      return row;
    }).toList());
    return new FormData(values, lists);
  }

  private static List<Map<String, Object>> stepRows(List<Step> steps) {
    List<Map<String, Object>> rows = new ArrayList<>();
    for (Step step : steps) {
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("no", rows.size() + 1);
      row.put("title", step.title());
      row.put("detail", step.detail());
      row.put("keyPoint", step.keyPoint());
      row.put("reason", step.reason());
      row.put("timeSec", step.timeSec());
      rows.add(row);
    }
    return rows;
  }

  /** その工程の検査項目と、記録済みの測定値（最初の3つ）。 */
  private static Map<String, Object> checkRow(ProductionOrder order, InspectionPlan plan) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("item", plan.item());
    row.put("spec", plan.spec());
    row.put("instrument", plan.instrument());
    row.put("frequency", plan.frequency());
    putMeasurements(row, order.measurementOf(plan.id()), 3);
    return row;
  }
}
