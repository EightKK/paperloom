package example.businessapp.shopfloor;

import example.businessapp.printing.PdfSender;
import example.businessapp.printing.PdfSender.PrintResult;
import example.businessapp.shopfloor.MesData.Item;
import example.businessapp.shopfloor.MesData.ProductionOrder;
import example.businessapp.shopfloor.ShopfloorDocuments.DocumentData;
import example.businessapp.shopfloor.ShopfloorDocuments.OperationRef;
import example.businessapp.shopfloor.ShopfloorDocuments.ScanTarget;
import example.businessapp.web.Pdfs;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 製造現場の API。画面（操作画面とモニタ）は、ここから印字データを受け取って描き、PDF もここで作る。
 *
 * <table>
 *   <caption>API</caption>
 *   <tr><td>GET /api/mes/state</td><td>指図の一覧と進み具合</td></tr>
 *   <tr><td>GET /api/mes/orders/{指図}/traveler</td><td>工程管理票の印字データ</td></tr>
 *   <tr><td>GET /api/mes/orders/{指図}/instruction?op=</td><td>作業指示書の印字データ（current・all・工程番号）</td></tr>
 *   <tr><td>GET /api/mes/orders/{指図}/traveler.pdf ほか</td><td>サーバで作る PDF</td></tr>
 *   <tr><td>POST /api/mes/scan/print?code=&amp;printer=</td><td>工程の QR を読んだ工程の作業指示書を、プリンタへ送る</td></tr>
 *   <tr><td>GET /api/mes/events</td><td>実績の更新の配信（Server-Sent Events）</td></tr>
 * </table>
 */
@RestController
@RequestMapping("/api/mes")
public class ShopfloorController {

  private final MesStore store;
  private final MesEvents events;
  private final ShopfloorDocuments documents;
  private final PdfSender sender;

  public ShopfloorController(MesStore store, MesEvents events, ShopfloorDocuments documents, PdfSender sender) {
    this.store = store;
    this.events = events;
    this.documents = documents;
    this.sender = sender;
  }

  /** 製造指図の一覧と進み具合。 */
  public record State(long revision, String updatedAt, boolean simulating, List<OrderSummary> orders) {}

  /** 製造指図1件の要約。current は現在の工程（作業中か、次に着手する工程。すべて完了なら null）。 */
  public record OrderSummary(
      String orderNo,
      String itemCode,
      String itemName,
      int quantity,
      String unit,
      String lotNo,
      String dueDate,
      String priority,
      String status,
      int completed,
      int total,
      OperationRef current,
      List<OperationRef> routing) {}

  /** 版と実績は、同じ時点の状態（スナップショット）を1回だけ読んで作る。別々に読むと組がずれる（MesStore）。 */
  @GetMapping("/state")
  public State state() {
    MesStore.Snapshot snapshot = store.snapshot();
    MesData mes = snapshot.data();
    List<OrderSummary> orders = mes.orders().stream().map(order -> summary(mes, order)).toList();
    return new State(snapshot.revision(), mes.updatedAt(), snapshot.simulating(), orders);
  }

  private static OrderSummary summary(MesData mes, ProductionOrder order) {
    Item item = mes.itemOf(order);
    return new OrderSummary(order.orderNo(), item.itemCode(), item.itemName(), order.quantity(), item.unit(),
        order.lotNo(), order.dueDate(), order.priority(), mes.orderStatusOf(order),
        mes.completedCountOf(order), item.routing().size(),
        ShopfloorDocuments.current(mes, order).orElse(null),
        item.routing().stream().map(OperationRef::of).toList());
  }

  @GetMapping("/orders/{orderNo}/traveler")
  public DocumentData traveler(@PathVariable String orderNo) {
    return documents.travelerData(store.current(), orderNo);
  }

  @GetMapping("/orders/{orderNo}/instruction")
  public DocumentData instruction(@PathVariable String orderNo, @RequestParam(defaultValue = "current") String op) {
    return documents.instructionData(store.current(), orderNo, op);
  }

  @GetMapping("/orders/{orderNo}/traveler.pdf")
  public ResponseEntity<byte[]> travelerPdf(@PathVariable String orderNo) {
    return Pdfs.inline(documents.travelerPdf(store.current(), orderNo), orderNo + "-traveler.pdf");
  }

  @GetMapping("/orders/{orderNo}/instruction.pdf")
  public ResponseEntity<byte[]> instructionPdf(
      @PathVariable String orderNo, @RequestParam(defaultValue = "current") String op) {
    return Pdfs.inline(documents.instructionPdf(store.current(), orderNo, op), orderNo + "-instruction-" + op + ".pdf");
  }

  /** 作業パック（工程管理票と全工程の作業指示書）。 */
  @GetMapping("/orders/{orderNo}/work-pack.pdf")
  public ResponseEntity<byte[]> workPack(@PathVariable String orderNo) {
    return Pdfs.inline(documents.workPack(store.current(), orderNo), orderNo + "-work-pack.pdf");
  }

  /** 日次の一括出力（未完了の指図の工程管理票）。 */
  @GetMapping("/open-travelers.pdf")
  public ResponseEntity<byte[]> openTravelers() {
    return Pdfs.inline(documents.openTravelers(store.current()), "open-travelers.pdf");
  }

  /** 工程の QR（OP:指図:工程）を読んだときの作業指示書。 */
  @GetMapping("/scan.pdf")
  public ResponseEntity<byte[]> scan(@RequestParam String code) {
    ShopfloorDocuments.ScanResult result = documents.onScan(store.current(), code);
    return Pdfs.inline(result.pdf(), result.orderNo() + "-" + result.seq() + ".pdf");
  }

  /**
   * 工程の QR を読んだら、その工程の作業指示書を、近くのプリンタ（設定の名前で選ぶ）へ送る。現場の端末には
   * 画面も印刷ダイアログもなくてよい（ADR 0007 の、画面のない発行）。
   *
   * <p>QR の中身と指図・工程を確かめてから PDF を作って送る。描けない部品があれば送らない（strict）。
   * 実績は1回だけ読む。確かめた工程と PDF にする工程を、同じ時点の実績から決めるため（模擬が途中で進めても組がずれない）。
   */
  @PostMapping("/scan/print")
  public PrintResult scanPrint(@RequestParam String code, @RequestParam String printer) {
    MesData mes = store.current();
    ScanTarget target = documents.readScan(mes, code);
    String jobName = "作業指示書 " + target.orderNo() + " 工程" + target.seq();
    return sender.send(printer, jobName, null,
        () -> documents.instructionPdf(mes, target.orderNo(), String.valueOf(target.seq()), true));
  }

  /** 指図の実績を1回分（20分）進める（模擬）。 */
  @PostMapping("/orders/{orderNo}/advance")
  public State advance(@PathVariable String orderNo) {
    store.current().order(orderNo);
    store.advance(List.of(orderNo));
    return state();
  }

  /** 模擬を動かす・止める。 */
  public record Simulation(boolean running) {}

  @PostMapping("/simulation")
  public State simulation(@RequestBody Simulation simulation) {
    store.simulate(simulation.running());
    return state();
  }

  @PostMapping("/reset")
  public State reset() {
    store.reset();
    return state();
  }

  @GetMapping(path = "/events", produces = "text/event-stream")
  public SseEmitter events() {
    return events.open();
  }
}
