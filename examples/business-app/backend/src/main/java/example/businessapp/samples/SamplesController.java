package example.businessapp.samples;

import dev.paperloom.pdf.RenderOptions;
import example.businessapp.forms.FormCatalog;
import example.businessapp.forms.PdfRenderer;
import example.businessapp.web.Pdfs;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 帳票の見本。画面で開いている帳票（一覧の帳票・版・試し刷りのデータ）を、サーバで PDF にする。
 * 画面と同じ帳票定義と印字データを使うので、ブラウザの印刷と並べて見比べられる。
 */
@RestController
@RequestMapping("/api/samples")
public class SamplesController {

  private final FormCatalog catalog;
  private final PdfRenderer renderer;

  public SamplesController(FormCatalog catalog, PdfRenderer renderer) {
    this.catalog = catalog;
    this.renderer = renderer;
  }

  @GetMapping("/pdf")
  public ResponseEntity<byte[]> pdf(
      @RequestParam String form,
      @RequestParam(required = false) Integer version,
      @RequestParam String dataset,
      @RequestParam(defaultValue = "0") int labelSkip) {
    FormCatalog.Resolved resolved = catalog.definition(form, version);
    byte[] pdf = renderer.get().render(resolved.definition(), catalog.dataset(form, dataset),
        RenderOptions.builder().title(resolved.title()).labelSkip(labelSkip).build());
    return Pdfs.inline(pdf, form + "-v" + resolved.version() + "-" + dataset + ".pdf");
  }
}
