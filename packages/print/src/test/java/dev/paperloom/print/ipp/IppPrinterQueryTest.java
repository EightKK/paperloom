package dev.paperloom.print.ipp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.paperloom.print.IppPrinter;
import dev.paperloom.print.JobState;
import dev.paperloom.print.JobStatus;
import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintReceipt;
import dev.paperloom.print.PrinterState;
import dev.paperloom.print.PrinterStatus;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** IppPrinter の status・job・cancel：送る要求と、応答から作る結果。 */
class IppPrinterQueryTest {

  FakeIppPrinter fake;
  IppPrinter printer;

  @BeforeEach
  void start() throws IOException {
    fake = FakeIppPrinter.start();
    printer = new IppPrinter(fake.address(), IppPrinterPrintTest.SETTINGS);
  }

  @AfterEach
  void stop() {
    fake.close();
  }

  @Test
  void 問い合わせた番号と異なるジョブの応答は受け付けない() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.success(request,
        IppPrinterPrintTest.job(43, 9, "none"))));
    PrintException error = assertThrows(PrintException.class, () -> printer.job(42));
    assertEquals(PrintException.Reason.INVALID_RESPONSE, error.reason());
    assertFalse(error.documentSent());
  }

  @Test
  void status_はプリンタの状態と理由と形式を返す() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.success(request,
        new IppGroup(IppTag.PRINTER_ATTRIBUTES, List.of(
            IppAttribute.of("printer-state", IppValue.enumValue(5)),
            IppAttribute.of("printer-state-reasons",
                IppValue.keyword("media-empty-error"), IppValue.keyword("toner-low-warning")),
            IppAttribute.of("printer-is-accepting-jobs", IppValue.bool(false)),
            IppAttribute.of("printer-make-and-model", new IppValue.Text(IppTag.TEXT_WITHOUT_LANGUAGE, "Example MFP")),
            IppAttribute.of("document-format-supported",
                IppValue.mimeMediaType("application/pdf"), IppValue.mimeMediaType("image/pwg-raster")))))));

    PrinterStatus status = printer.status();

    assertEquals(new PrinterStatus(PrinterState.STOPPED, List.of("media-empty-error", "toner-low-warning"), false,
        "Example MFP", List.of("application/pdf", "image/pwg-raster")), status);
    assertTrue(status.supports("application/pdf"));
  }

  @Test
  void status_のプリンタからの文字列は_制御文字を除いて長さを切る() {
    String hostile = IppPrinterFailureTest.HOSTILE_TEXT;
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.success(request,
        new IppGroup(IppTag.PRINTER_ATTRIBUTES, List.of(
            IppAttribute.of("printer-state-reasons", IppValue.keyword(hostile)),
            IppAttribute.of("printer-make-and-model", new IppValue.Text(IppTag.TEXT_WITHOUT_LANGUAGE, hostile)),
            IppAttribute.of("document-format-supported", IppValue.mimeMediaType(hostile)))))));

    PrinterStatus status = printer.status();

    for (String text : List.of(
        status.makeAndModel(), status.stateReasons().getFirst(), status.documentFormats().getFirst())) {
      IppPrinterFailureTest.assertNoControlCharacters(text);
      assertEquals(255, text.length());
      assertTrue(text.startsWith("evil  FAKE LOG LINE  [2J "), text);
    }
  }

  @Test
  void ジョブとプリンタが無視した指定の文字列も_制御文字を除いて長さを切る() {
    String hostile = IppPrinterFailureTest.HOSTILE_TEXT;
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.success(request,
        new IppGroup(IppTag.UNSUPPORTED_ATTRIBUTES, List.of(IppAttribute.of(hostile, IppValue.keyword("x")))),
        IppPrinterPrintTest.job(7, 5, hostile))));

    JobStatus job = printer.job(7);
    PrintReceipt receipt = printer.print(IppPrinterPrintTest.PDF);

    for (String text : List.of(
        job.stateReasons().getFirst(), receipt.job().orElseThrow().stateReasons().getFirst(),
        receipt.ignoredAttributes().getFirst())) {
      IppPrinterFailureTest.assertNoControlCharacters(text);
      assertEquals(255, text.length());
    }
  }

  @Test
  void status_は必要な属性だけを問い合わせる() {
    printer.status();

    IppMessage request = fake.last().request();
    assertEquals(IppOperation.GET_PRINTER_ATTRIBUTES, request.code());
    assertEquals(List.of("attributes-charset", "attributes-natural-language", "printer-uri", "requesting-user-name",
        "requested-attributes"), request.names(IppTag.OPERATION_ATTRIBUTES));
    assertEquals(
        List.of("printer-state", "printer-state-reasons", "printer-is-accepting-jobs", "printer-make-and-model",
            "document-format-supported"),
        request.attribute(IppTag.OPERATION_ATTRIBUTES, "requested-attributes").orElseThrow().texts());
    assertEquals(List.of("paperloom"),
        request.attribute(IppTag.OPERATION_ATTRIBUTES, "requesting-user-name").orElseThrow().texts());
  }

  @Test
  void status_で分からない項目は既定の値にする() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.success(request,
        new IppGroup(IppTag.PRINTER_ATTRIBUTES, List.of(
            IppAttribute.of("printer-state", IppValue.enumValue(99)),
            IppAttribute.of("printer-state-reasons", IppValue.keyword("none")))))));

    PrinterStatus status = printer.status();

    assertEquals(new PrinterStatus(PrinterState.UNKNOWN, List.of(), true, "", List.of()), status);
  }

  @Test
  void job_はジョブの番号を付けて問い合わせ_状態を返す() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.success(request,
        IppPrinterPrintTest.job(7, 9, "job-completed-successfully"))));

    JobStatus job = printer.job(7);

    assertEquals(new JobStatus(7, JobState.COMPLETED, List.of("job-completed-successfully")), job);
    IppMessage request = fake.last().request();
    assertEquals(IppOperation.GET_JOB_ATTRIBUTES, request.code());
    assertEquals(List.of("attributes-charset", "attributes-natural-language", "printer-uri", "job-id",
        "requesting-user-name", "requested-attributes"), request.names(IppTag.OPERATION_ATTRIBUTES));
    assertEquals(IppAttribute.of("job-id", IppValue.integer(7)),
        request.attribute(IppTag.OPERATION_ATTRIBUTES, "job-id").orElseThrow());
    assertEquals(List.of("job-id", "job-state", "job-state-reasons"),
        request.attribute(IppTag.OPERATION_ATTRIBUTES, "requested-attributes").orElseThrow().texts());
  }

  @Test
  void job_でプリンタがジョブを知らなければ_REJECTED() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.response(request, 0x0406)));

    PrintException error = assertThrows(PrintException.class, () -> printer.job(7));

    assertEquals(PrintException.Reason.REJECTED, error.reason());
    assertTrue(error.getMessage().contains("client-error-not-found"), error.getMessage());
  }

  @Test
  void cancel_はジョブの番号を付けて取り消す() {
    printer.cancel(12);

    IppMessage request = fake.last().request();
    assertEquals(IppOperation.CANCEL_JOB, request.code());
    assertEquals(List.of("attributes-charset", "attributes-natural-language", "printer-uri", "job-id",
        "requesting-user-name"), request.names(IppTag.OPERATION_ATTRIBUTES));
    assertEquals(IppAttribute.of("job-id", IppValue.integer(12)),
        request.attribute(IppTag.OPERATION_ATTRIBUTES, "job-id").orElseThrow());
  }

  @Test
  void job_と_cancel_は印刷したときの利用者の名前で名乗れる() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.success(request,
        IppPrinterPrintTest.job(7, 9, "none"))));

    printer.job(7, "tanaka");
    List<String> job = userName(fake.last().request());
    printer.cancel(7, " sato\r\n");
    List<String> cancel = userName(fake.last().request());
    printer.cancel(7, null);
    List<String> fallback = userName(fake.last().request());
    printer.job(7);
    List<String> plain = userName(fake.last().request());

    assertEquals(List.of("tanaka"), job);
    // PrintOptions.userName と同じく、制御文字を空白にして前後の空白を取る。
    assertEquals(List.of("sato"), cancel);
    assertEquals(List.of("paperloom"), fallback);
    assertEquals(List.of("paperloom"), plain);
  }

  private static List<String> userName(IppMessage request) {
    return request.attribute(IppTag.OPERATION_ATTRIBUTES, "requesting-user-name").orElseThrow().texts();
  }

  @Test
  void もう取り消せないジョブの_cancel_は_REJECTED_で文書を送っていない() {
    fake.respond(request -> FakeIppPrinter.Reply.ipp(FakeIppPrinter.response(request, 0x0404)));

    PrintException error = assertThrows(PrintException.class, () -> printer.cancel(12));

    assertEquals(PrintException.Reason.REJECTED, error.reason());
    assertFalse(error.documentSent());
  }

  @Test
  void ジョブの番号が_1_より小さければ送らずに断る() {
    assertThrows(IllegalArgumentException.class, () -> printer.job(0));
    assertThrows(IllegalArgumentException.class, () -> printer.cancel(-1));
    assertEquals(List.of(), fake.received());
  }
}
