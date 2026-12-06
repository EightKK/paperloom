package example.businessapp.shopfloor;

import dev.paperloom.pdf.definition.FormData;
import example.businessapp.shopfloor.MesData.InspectionPlan;
import example.businessapp.shopfloor.MesData.Item;
import example.businessapp.shopfloor.MesData.MaterialIssue;
import example.businessapp.shopfloor.MesData.MaterialRequirement;
import example.businessapp.shopfloor.MesData.Operation;
import example.businessapp.shopfloor.MesData.OperationProgress;
import example.businessapp.shopfloor.MesData.ProductionOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 工程管理票の印字データ。指図の値と、工程・材料・検査の一覧に実績を入れる（入口は {@link ShopfloorFormData}）。 */
final class TravelerFormData {

  private TravelerFormData() {}

  static FormData of(MesData mes, ProductionOrder order) {
    Item item = mes.itemOf(order);
    Map<String, Object> values = ShopfloorFormData.orderValues(item, order);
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
    values.put("orderStatus", mes.orderStatusOf(order));
    values.put("completedOps", mes.completedCountOf(order));
    values.put("currentOp", mes.currentOperation(order).map(op -> op.seq() + "　" + op.name()).orElse("全工程 完了"));
    values.put("goodQty", latestGoodQty(item, order));
    values.put("defectQty", item.routing().stream().mapToInt(op -> orZero(order.progressOf(op.seq()).ngQty())).sum());
    values.put("updatedAt", ShopfloorFormData.fullDateTime(mes.updatedAt()));

    Map<String, List<Map<String, Object>>> lists = new LinkedHashMap<>();
    lists.put("operations", item.routing().stream().map(op -> operationRow(order, op)).toList());
    lists.put("materials", materialRows(item, order));
    lists.put("inspections", item.inspections().stream().map(plan -> inspectionRow(order, plan)).toList());
    return new FormData(values, lists);
  }

  private static Map<String, Object> operationRow(ProductionOrder order, Operation op) {
    OperationProgress progress = order.progressOf(op.seq());
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("seq", op.seq());
    row.put("name", op.name());
    row.put("workCenter", op.workCenter());
    row.put("machine", op.machine());
    row.put("setupMin", op.setupMin());
    row.put("runMin", ShopfloorFormData.round(op.runMinPerPc(), 2));
    row.put("stdHours", ShopfloorFormData.round((op.setupMin() + op.runMinPerPc() * order.quantity()) / 60, 1));
    row.put("status", progress.status());
    row.put("startedAt", ShopfloorFormData.shortDateTime(progress.startedAt()));
    row.put("finishedAt", ShopfloorFormData.shortDateTime(progress.finishedAt()));
    row.put("operator", progress.operator());
    row.put("goodQty", progress.goodQty());
    row.put("ngQty", progress.ngQty());
    row.put("scanCode", ShopfloorFormData.scanCodeOf(order, op.seq()));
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
      row.put("requiredQty", ShopfloorFormData.round(material.perUnit() * order.quantity(), 2));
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
    ShopfloorFormData.putMeasurements(row, order.measurementOf(plan.id()), 5);
    return row;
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
}
