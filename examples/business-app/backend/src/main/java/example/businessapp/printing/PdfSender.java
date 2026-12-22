package example.businessapp.printing;

import dev.paperloom.print.JobStatus;
import dev.paperloom.print.NetworkPrinter;
import dev.paperloom.print.PrintDocument;
import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintOptions;
import dev.paperloom.print.PrintProtocol;
import dev.paperloom.print.PrintReceipt;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * サーバで作った PDF を、設定したプリンタへ送る。
 *
 * <p>プリンタへ送れなかったときの PrintException は、そのまま呼び出し側へ投げる（ApiErrors が 502 などにする）。
 * 文書を送り始めた後の失敗（documentSent）は印刷されたかもしれないので、ここで送り直さない。自動で送り直すと、
 * ラベルや伝票が二重に出るため。
 */
@Component
public class PdfSender {

  private final Printers printers;

  public PdfSender(Printers printers) {
    this.printers = printers;
  }

  /**
   * プリンタが受け取った結果。画面に返す。
   *
   * @param printer プリンタの名前（設定の名前。URI は返さない）
   * @param jobId プリンタが付けたジョブの番号。IPP だけで分かり、Raw と LPR では null
   * @param jobState ジョブの状態（JobState の名前）。IPP だけで分かり、Raw と LPR では null
   * @param ignoredAttributes プリンタが守れずに無視した指定（IPP の属性の名前）。空ならすべて受け入れられた
   */
  public record PrintResult(String printer, Integer jobId, String jobState, List<String> ignoredAttributes) {

    static PrintResult of(String printer, PrintReceipt receipt) {
      JobStatus job = receipt.job().orElse(null);
      return new PrintResult(printer, job == null ? null : job.id(), job == null ? null : job.state().name(),
          receipt.ignoredAttributes());
    }
  }

  /**
   * 名前で選んだプリンタへ PDF を送る。プリンタの名前と部数を確かめてから PDF を作る（誤った指定や
   * 送り方で伝えられない指定で、時間のかかる PDF づくりをしないため）。
   *
   * @param printerName 設定したプリンタの名前
   * @param jobName プリンタの履歴に出るジョブの名前
   * @param copies 部数。null ならプリンタの既定
   * @param pdf PDF を作る処理
   * @throws java.util.NoSuchElementException その名前のプリンタを設定していない
   * @throws IllegalArgumentException 部数が範囲外
   * @throws PrintException プリンタへ送れなかった、または送り方で伝えられない指定がある
   */
  public PrintResult send(String printerName, String jobName, Integer copies, Supplier<byte[]> pdf) {
    NetworkPrinter printer = printers.get(printerName);
    PrintProtocol protocol = printer.address().protocol();
    PrintOptions options = optionsFor(protocol, jobName, copies);
    if (protocol == PrintProtocol.RAW && !options.specified().isEmpty()) {
      // ライブラリも断るが、それは PDF を作った後になる。
      throw new PrintException(PrintException.Reason.UNSUPPORTED_OPTION,
          "Raw（socket://）では印刷の指定を伝えられません：" + String.join("・", options.specified()));
    }
    PrintReceipt receipt = printer.print(PrintDocument.pdf(pdf.get()), options);
    return PrintResult.of(printerName, receipt);
  }

  /**
   * 送り方ごとの印刷の指定。
   *
   * <p>Raw は指定を何も伝えられず、LPR は部数しか伝えられない。ライブラリは、伝えられない指定を黙って捨てずに
   * 断る（PrintException の UNSUPPORTED_OPTION。「2部のつもりが1部」を防ぐため）ので、何を付けるかは
   * アプリが送り方を見て決める。
   *
   * <ul>
   *   <li>拡大・縮小しない（ACTUAL_SIZE）は IPP にだけ付ける。帳票とラベルは mm で定義しているので、複合機の既定の
   *       「用紙に合わせる」で縮むと、枠やバーコードの大きさが変わる。Raw と LPR では、プリンタの側の設定に任せる。
   *   <li>部数は、求められたら IPP と LPR に付ける。Raw に2部以上を求められたときも付けて、{@link #send} が断る
   *       （1部だけ出して成功と返すと、足りない分に気づけないため）。Raw の1部は、何も付けずに送るのと同じなので付けない。
   * </ul>
   */
  static PrintOptions optionsFor(PrintProtocol protocol, String jobName, Integer copies) {
    PrintOptions.Builder builder = PrintOptions.builder().jobName(jobName);
    if (protocol == PrintProtocol.IPP) {
      builder.scaling(PrintOptions.Scaling.ACTUAL_SIZE);
    }
    if (copies != null && !(protocol == PrintProtocol.RAW && copies == 1)) {
      builder.copies(copies);
    }
    return builder.build();
  }
}
