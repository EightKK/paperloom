package dev.paperloom.print;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** プリンタの状態。 */
class PrinterStatusTest {

  @Test
  void 形式は大文字と小文字を区別せずに比べる() {
    // MIME の型と副型は大文字と小文字を区別しない（RFC 2045）。プリンタが大文字で答えることがある。
    PrinterStatus status =
        new PrinterStatus(PrinterState.IDLE, List.of(), true, "", List.of("Application/PDF", "image/pwg-raster"));

    assertTrue(status.supports("application/pdf"));
    assertTrue(status.supports("IMAGE/PWG-RASTER"));
    assertFalse(status.supports("image/urf"));
  }

  @Test
  void 形式が分からなければ_どの形式も印刷できるとはいわない() {
    assertFalse(PrinterStatus.reachable().supports("application/pdf"));
  }
}
