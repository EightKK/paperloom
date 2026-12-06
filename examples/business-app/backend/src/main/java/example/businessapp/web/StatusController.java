package example.businessapp.web;

import example.businessapp.forms.PdfRenderer;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** サーバの状態。画面は、サーバに繋がるか、PDF を作れるか（書体があるか）を見て、ボタンを出し分ける。 */
@RestController
public class StatusController {

  private final PdfRenderer renderer;

  public StatusController(PdfRenderer renderer) {
    this.renderer = renderer;
  }

  /** @param pdf サーバで PDF を作れるか */
  public record Status(boolean pdf, String message) {}

  /** PDF を作れるかは、PDF を作るとき（PdfRenderer）と同じ判断にする。書体のフォルダがあるだけでは作れない。 */
  @GetMapping("/api/status")
  public Status status() {
    Optional<String> reason = renderer.unavailableReason();
    return new Status(reason.isEmpty(), reason.orElse("サーバで PDF を作れます"));
  }
}
