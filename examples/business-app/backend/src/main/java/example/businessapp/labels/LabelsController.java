package example.businessapp.labels;

import example.businessapp.web.Pdfs;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 得意先ごとのラベルの API。画面は印字データと帳票定義を受け取って描き（ブラウザで印刷）、
 * 出荷のすべての箱のラベルを1つにした PDF はサーバで作る。
 */
@RestController
@RequestMapping("/api/labels")
public class LabelsController {

  private final LabelsService labels;

  public LabelsController(LabelsService labels) {
    this.labels = labels;
  }

  @GetMapping("/shipments")
  public List<LabelsService.ShipmentSummary> shipments() {
    return labels.shipments();
  }

  @GetMapping("/shipments/{shipmentNo}")
  public LabelsService.ShipmentLabels shipment(@PathVariable String shipmentNo) {
    return labels.labels(shipmentNo);
  }

  @GetMapping("/shipments/{shipmentNo}/labels.pdf")
  public ResponseEntity<byte[]> pdf(@PathVariable String shipmentNo) {
    return Pdfs.inline(labels.pdf(shipmentNo), shipmentNo + "-labels.pdf");
  }

  @GetMapping("/setup")
  public LabelsService.SetupView setup() {
    return labels.setup();
  }

  /** 得意先 E のラベルを足す（帳票定義のファイルとマスタの行と派生項目だけ）。 */
  @PostMapping("/setup/customer-e")
  public LabelsService.SetupView addCustomerE() {
    return labels.addCustomerE();
  }

  /** 誤りのある帳票定義を置いて読み直す（断られることを確かめる）。 */
  @PostMapping("/setup/broken")
  public LabelsService.SetupView addBroken() {
    return labels.addBrokenDefinition();
  }

  @PostMapping("/setup/reset")
  public LabelsService.SetupView reset() {
    return labels.reset();
  }
}
