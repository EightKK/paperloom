package example.businessapp.shopfloor;

import dev.paperloom.pdf.definition.FormData;
import example.businessapp.shopfloor.MesData.InspectionPlan;
import example.businessapp.shopfloor.MesData.Item;
import example.businessapp.shopfloor.MesData.Operation;
import example.businessapp.shopfloor.MesData.ProductionOrder;
import example.businessapp.shopfloor.MesData.Step;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 作業指示書（工程1つ分）の印字データ。手順・検査・治工具の一覧と保護具の要否を入れる（入口は {@link ShopfloorFormData}）。 */
final class InstructionFormData {

  /** 保護具の種類と、帳票定義の項目名。 */
  private static final Map<String, String> PPE_FIELDS =
      Map.of("glasses", "ppeGlasses", "gloves", "ppeGloves", "earplugs", "ppeEarplugs", "shoes", "ppeShoes");

  private InstructionFormData() {}

  static FormData of(MesData mes, ProductionOrder order, Operation op) {
    Item item = mes.itemOf(order);
    MesData.Instruction instruction = op.instruction();
    Map<String, Object> values = ShopfloorFormData.orderValues(item, order);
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
    values.put("runMinPerPc", ShopfloorFormData.round(op.runMinPerPc(), 2));
    values.put("opStatus", order.progressOf(op.seq()).status());
    values.put("figure", op.figure());
    PPE_FIELDS.forEach((kind, field) -> values.put(field, instruction.ppe().contains(kind) ? "yes" : "no"));
    values.put("hazard", instruction.hazard());
    values.put("scanCode", ShopfloorFormData.scanCodeOf(order, op.seq()));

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
    ShopfloorFormData.putMeasurements(row, order.measurementOf(plan.id()), 3);
    return row;
  }
}
