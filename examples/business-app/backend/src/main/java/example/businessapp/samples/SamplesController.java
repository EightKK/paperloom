package example.businessapp.samples;

import dev.paperloom.pdf.RenderOptions;
import example.businessapp.forms.FormCatalog;
import example.businessapp.forms.PdfRenderer;
import example.businessapp.printing.PdfSender;
import example.businessapp.printing.PdfSender.PrintResult;
import example.businessapp.web.Pdfs;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 帳票の見本。画面で開いている帳票（一覧の帳票・版・試し刷りのデータ）を、サーバで PDF にする。
 * 画面と同じ帳票定義と印字データを使うので、ブラウザの印刷と並べて見比べられる。
 * 同じ PDF を、設定したプリンタへ直接送ることもできる（印刷ダイアログを通さない）。
 */
@RestController
@RequestMapping("/api/samples")
public class SamplesController {

  private final FormCatalog catalog;
  private final PdfRenderer renderer;
  private final PdfSender sender;

  public SamplesController(FormCatalog catalog, PdfRenderer renderer, PdfSender sender) {
    this.catalog = catalog;
    this.renderer = renderer;
    this.sender = sender;
  }

  @GetMapping("/pdf")
  public ResponseEntity<byte[]> pdf(
      @RequestParam String form,
      @RequestParam(required = false) Integer version,
      @RequestParam String dataset,
      @RequestParam(defaultValue = "0") int labelSkip) {
    checkLabelSkip(labelSkip);
    FormCatalog.Resolved resolved = catalog.definition(form, version);
    byte[] pdf = renderer.get().render(resolved.definition(), catalog.dataset(form, dataset),
        RenderOptions.builder().title(resolved.title()).labelSkip(labelSkip).build());
    return Pdfs.inline(pdf, form + "-v" + resolved.version() + "-" + dataset + ".pdf");
  }

  /**
   * 帳票の見本を PDF にして、設定したプリンタ（名前で選ぶ）へ送る。
   *
   * <p>画面の PDF と違い、描けない部品が1つでもあれば送らない（strict。ApiErrors が 422 にする）。画面の PDF は
   * 見て確かめるためのものだが、プリンタへ送ると、バーコードの欠けた帳票などがそのまま紙になって現場へ出てしまうため。
   *
   * @param copies 部数（省くとプリンタの既定）。IPP と LPR だけが伝えられ、Raw に2部以上を求めると 400
   */
  @PostMapping("/print")
  public PrintResult print(
      @RequestParam String form,
      @RequestParam(required = false) Integer version,
      @RequestParam String dataset,
      @RequestParam(defaultValue = "0") int labelSkip,
      @RequestParam String printer,
      @RequestParam(required = false) Integer copies) {
    checkLabelSkip(labelSkip);
    FormCatalog.Resolved resolved = catalog.definition(form, version);
    String jobName = resolved.title() + " v" + resolved.version() + " " + dataset;
    return sender.send(printer, jobName, copies, () -> renderer.get().render(resolved.definition(),
        catalog.dataset(form, dataset),
        RenderOptions.builder().title(resolved.title()).labelSkip(labelSkip).strict(true).build()));
  }

  /**
   * 飛ばすラベルの面の数を、PDF を作る前に確かめる（負なら IllegalArgumentException。ApiErrors が 400 にする）。
   * PDF を作るライブラリも断るが、その断り（IllegalStateException）は 409 になり、要求の誤りだと画面に伝わらないため。
   */
  private static void checkLabelSkip(int labelSkip) {
    if (labelSkip < 0) {
      throw new IllegalArgumentException("labelSkip（飛ばすラベルの面の数）は 0 以上にしてください：" + labelSkip);
    }
  }
}
