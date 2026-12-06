package example.businessapp.shopfloor;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * 製造実行システム（MES）から受け取るデータ。作例では data/orders.json を読む。
 * 帳票の印字データとは別の、業務の形のまま持つ。印字データへの変換は {@link ShopfloorFormData}。
 *
 * <p>実際の業務では、ここが製造指図・品目の工程表・作業標準・実績の表を読む処理になる。
 *
 * @param updatedAt 最終更新（YYYY-MM-DDTHH:mm）
 */
public record MesData(String updatedAt, Map<String, Item> items, List<ProductionOrder> orders) {

  private static final ObjectMapper JSON =
      new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

  public static MesData load(Path file) throws IOException {
    return JSON.readValue(file.toFile(), MesData.class);
  }

  public ProductionOrder order(String orderNo) {
    return orders.stream()
        .filter(order -> order.orderNo().equals(orderNo))
        .findFirst()
        .orElseThrow(() -> new NoSuchElementException("製造指図 " + orderNo + " がありません"));
  }

  public Item itemOf(ProductionOrder order) {
    Item item = items.get(order.itemCode());
    if (item == null) {
      throw new NoSuchElementException("品目 " + order.itemCode() + " がありません（指図 " + order.orderNo() + "）");
    }
    return item;
  }

  /** 作業中の工程。なければ、まだ終わっていない最初の工程。すべて完了なら空。 */
  public Optional<Operation> currentOperation(ProductionOrder order) {
    List<Operation> routing = itemOf(order).routing();
    return routing.stream()
        .filter(op -> order.progressOf(op.seq()).isRunning())
        .findFirst()
        .or(() -> routing.stream().filter(op -> !order.progressOf(op.seq()).isDone()).findFirst());
  }

  /** 指図の状態（PLANNED・RUNNING・DONE）。工程表のすべての工程の実績から決める。 */
  public String orderStatusOf(ProductionOrder order) {
    List<OperationProgress> all = itemOf(order).routing().stream().map(op -> order.progressOf(op.seq())).toList();
    if (all.stream().allMatch(OperationProgress::isDone)) {
      return "DONE";
    }
    return all.stream().anyMatch(progress -> !"PLANNED".equals(progress.status())) ? "RUNNING" : "PLANNED";
  }

  /** 完了した工程の数。 */
  public int completedCountOf(ProductionOrder order) {
    return (int) itemOf(order).routing().stream().filter(op -> order.progressOf(op.seq()).isDone()).count();
  }

  /** 品目。工程表（routing）・使用材料・検査項目を持つ。 */
  public record Item(
      String itemCode,
      String itemName,
      String drawingNo,
      String drawingRevision,
      String material,
      String unit,
      List<Operation> routing,
      List<MaterialRequirement> materials,
      List<InspectionPlan> inspections) {

    public Operation operation(int seq) {
      return routing.stream()
          .filter(op -> op.seq() == seq)
          .findFirst()
          .orElseThrow(() -> new NoSuchElementException("工程 " + seq + " がありません（品目 " + itemCode + "）"));
    }
  }

  /**
   * 工程（工程表の1行）。
   *
   * @param figure 作業指示書の図（turning・milling・grinding・inspection・none）
   * @param program NC のプログラム。ない工程は null
   */
  public record Operation(
      int seq,
      String code,
      String name,
      String workCenter,
      String machine,
      int setupMin,
      double runMinPerPc,
      String figure,
      String program,
      Instruction instruction) {}

  /** 工程の作業標準（作業指示書の中身）。 */
  public record Instruction(
      String docNo,
      String revision,
      String revisedOn,
      String author,
      String checker,
      String approver,
      List<String> ppe,
      String hazard,
      List<Step> steps,
      List<Tool> tools) {}

  /** @param timeSec 標準の時間（秒）。ない手順は null */
  public record Step(String title, String detail, String keyPoint, String reason, Integer timeSec) {}

  public record Tool(String kind, String code, String name, String note) {}

  /** @param perUnit 1個あたりの所要量 */
  public record MaterialRequirement(String partNo, String partName, String kind, double perUnit, String unit) {}

  /** 検査項目。lower・upper は、数値の規格がない項目（外観など）では null。 */
  public record InspectionPlan(
      String id,
      int opSeq,
      String item,
      String spec,
      Double lower,
      Double upper,
      String unit,
      String instrument,
      String frequency) {}

  /** 製造指図（1つのロットを作る指示）と、その実績。 */
  public record ProductionOrder(
      String orderNo,
      String itemCode,
      String lotNo,
      int quantity,
      String customer,
      String customerPartNo,
      String priority,
      String plannedStart,
      String plannedEnd,
      String dueDate,
      String issuedOn,
      String issuedBy,
      String specialInstructions,
      String changeNotice,
      Map<String, OperationProgress> progress,
      Map<String, MaterialIssue> materialIssues,
      Map<String, Measurement> measurements) {

    /** 工程の実績。記録のない工程は未着手。 */
    public OperationProgress progressOf(int seq) {
      OperationProgress value = progress == null ? null : progress.get(String.valueOf(seq));
      return value == null ? OperationProgress.PLANNED : value;
    }

    public MaterialIssue issueOf(String partNo) {
      return materialIssues == null ? null : materialIssues.get(partNo);
    }

    public Measurement measurementOf(String inspectionId) {
      return measurements == null ? null : measurements.get(inspectionId);
    }
  }

  /**
   * 工程の実績。日時は YYYY-MM-DDTHH:mm。まだない値は null。
   *
   * @param status PLANNED・RUNNING・DONE・HOLD
   */
  public record OperationProgress(
      String status, String startedAt, String finishedAt, String operator, Integer goodQty, Integer ngQty) {

    static final OperationProgress PLANNED = new OperationProgress("PLANNED", null, null, null, null, null);

    public boolean isDone() {
      return "DONE".equals(status);
    }

    public boolean isRunning() {
      return "RUNNING".equals(status);
    }
  }

  public record MaterialIssue(String lot, int qty) {}

  /** 測定値。判定がまだなら judgment は null。 */
  public record Measurement(List<Double> values, String judgment) {}
}
