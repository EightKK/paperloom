package example.businessapp.printing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.paperloom.print.JobState;
import dev.paperloom.print.JobStatus;
import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintOptions;
import dev.paperloom.print.PrintProtocol;
import dev.paperloom.print.PrintReceipt;
import dev.paperloom.print.PrinterAddress;
import example.businessapp.AppProperties;
import example.businessapp.AppProperties.PrinterSetting;
import example.businessapp.printing.PdfSender.PrintResult;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** 送り方ごとの印刷の指定と、画面に返す結果。 */
class PdfSenderTest {

  @Test
  void IPP_には拡大縮小しない指定と部数を付ける() {
    PrintOptions options = PdfSender.optionsFor(PrintProtocol.IPP, "納品書", 2);
    assertThat(options.specified()).containsExactly("copies", "scaling");
    assertThat(options.scaling()).contains(PrintOptions.Scaling.ACTUAL_SIZE);
    assertThat(options.jobName()).isEqualTo("納品書");
    assertThat(PdfSender.optionsFor(PrintProtocol.IPP, "納品書", null).specified()).containsExactly("scaling");
  }

  @Test
  void LPR_には部数だけを付ける() {
    assertThat(PdfSender.optionsFor(PrintProtocol.LPR, "納品書", 3).specified()).containsExactly("copies");
    assertThat(PdfSender.optionsFor(PrintProtocol.LPR, "納品書", null).specified()).isEmpty();
  }

  @Test
  void Raw_には1部なら何も付けず_2部以上は付けて断れるようにする() {
    assertThat(PdfSender.optionsFor(PrintProtocol.RAW, "ラベル", null).specified()).isEmpty();
    assertThat(PdfSender.optionsFor(PrintProtocol.RAW, "ラベル", 1).specified()).isEmpty();
    assertThat(PdfSender.optionsFor(PrintProtocol.RAW, "ラベル", 2).specified()).containsExactly("copies");
  }

  @Test
  void プリンタの名前と部数の誤りは_PDF_を作る前に断る() {
    // 192.0.2.0/24 は文書用のアドレス（RFC 5737）。ここへは接続しない（断るのは接続より前）。
    AppProperties properties =
        new AppProperties("../../../samples", "data", "../../../fonts", "work", List.of(new PrinterSetting("label", "socket://192.0.2.30")));
    PdfSender sender = new PdfSender(new Printers(properties));
    Supplier<byte[]> pdf = () -> {
      throw new AssertionError("PDF を作った");
    };

    assertThatThrownBy(() -> sender.send("label", "ラベル", 0, pdf)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> sender.send("nowhere", "ラベル", null, pdf)).isInstanceOf(NoSuchElementException.class);
    // Raw では部数を伝えられない。
    assertThatThrownBy(() -> sender.send("label", "ラベル", 2, pdf))
        .isInstanceOfSatisfying(PrintException.class, error -> {
          assertThat(error.reason()).isEqualTo(PrintException.Reason.UNSUPPORTED_OPTION);
          assertThat(error.documentSent()).isFalse();
        });
  }

  @Test
  void IPP_の受け取りの記録からジョブの番号と状態を返す() {
    PrinterAddress office = PrinterAddress.parse("ipp://192.0.2.20/ipp/print");
    PrintReceipt receipt = new PrintReceipt(
        office, Optional.of(new JobStatus(42, JobState.PENDING, List.of())), List.of("print-scaling"));
    assertThat(PrintResult.of("office", receipt))
        .isEqualTo(new PrintResult("office", 42, "PENDING", List.of("print-scaling")));
  }

  @Test
  void ジョブの番号のない送り方では番号と状態を_null_にする() {
    PrinterAddress label = PrinterAddress.parse("socket://192.0.2.30");
    assertThat(PrintResult.of("label", new PrintReceipt(label, Optional.empty(), List.of())))
        .isEqualTo(new PrintResult("label", null, null, List.of()));
  }
}
