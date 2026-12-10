package example.businessapp.printing;

import dev.paperloom.print.PrintProtocol;
import dev.paperloom.print.PrinterStatus;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 設定したプリンタの一覧と状態。画面は、プリンタが1台以上あるときだけ「プリンタへ送る」を出す。
 *
 * <p>プリンタの URI（アドレス）は返さない。画面に要るのは選ぶための名前と送り方だけで、社内の機器の
 * アドレスを、画面を開ける人すべてに見せる理由がないため。
 */
@RestController
@RequestMapping("/api/printers")
public class PrintersController {

  private final Printers printers;

  public PrintersController(Printers printers) {
    this.printers = printers;
  }

  /** プリンタの名前と送り方（IPP・RAW・LPR）。送り方で、伝えられる指定（部数など）が変わる。 */
  public record PrinterSummary(String name, PrintProtocol protocol) {}

  /**
   * プリンタの状態。Raw と LPR では接続できることだけが分かり、state は UNKNOWN になる。
   *
   * @param state 状態（IDLE・PROCESSING・STOPPED・UNKNOWN）
   * @param stateReasons 状態の理由（media-empty-error など）
   * @param acceptingJobs 印刷を受け付けているか
   * @param makeAndModel メーカーと機種。分からなければ空の文字列
   * @param documentFormats 印刷できる文書の形式（MIME タイプ）。分からなければ空
   */
  public record StatusView(
      String state, List<String> stateReasons, boolean acceptingJobs, String makeAndModel,
      List<String> documentFormats) {

    static StatusView of(PrinterStatus status) {
      return new StatusView(status.state().name(), status.stateReasons(), status.acceptingJobs(),
          status.makeAndModel(), status.documentFormats());
    }
  }

  @GetMapping
  public List<PrinterSummary> list() {
    return printers.names().stream()
        .map(name -> new PrinterSummary(name, printers.get(name).address().protocol()))
        .toList();
  }

  /** プリンタに問い合わせる。接続できないときは PrintException（ApiErrors が 502 にする）。 */
  @GetMapping("/{name}/status")
  public StatusView status(@PathVariable String name) {
    return StatusView.of(printers.get(name).status());
  }
}
