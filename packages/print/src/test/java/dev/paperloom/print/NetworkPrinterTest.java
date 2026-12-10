package dev.paperloom.print;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 送り先からプリンタを作るときの確かめ。通信はしない。 */
class NetworkPrinterTest {

  private static final PrinterAddress IPP = PrinterAddress.parse("ipp://printer.example/ipp/print");
  private static final PrinterAddress RAW = PrinterAddress.parse("socket://printer.example");
  private static final PrinterAddress LPR = PrinterAddress.parse("lpd://printer.example/q");

  @ParameterizedTest
  @ValueSource(strings = {"ipp://printer.example/ipp/print", "socket://printer.example", "lpd://printer.example/q"})
  void 送り方ごとの実装を作る(String uri) {
    NetworkPrinter printer = NetworkPrinter.of(uri);

    assertEquals(PrinterAddress.parse(uri), printer.address());
    Class<?> expected = switch (printer.address().protocol()) {
      case IPP -> IppPrinter.class;
      case RAW -> RawPrinter.class;
      case LPR -> LprPrinter.class;
    };
    assertInstanceOf(expected, printer);
  }

  @ParameterizedTest
  @ValueSource(strings = {"ipp://printer.example/ipp/print", "socket://printer.example", "lpd://printer.example/q"})
  void 接続の設定がなければ作るときに断る(String uri) {
    NullPointerException error = assertThrows(NullPointerException.class, () -> NetworkPrinter.of(uri, null));
    assertEquals("settings", error.getMessage());
  }

  @Test
  void 実装を直接作るときも_設定と送り先を確かめる() {
    assertThrows(NullPointerException.class, () -> new RawPrinter(RAW, null));
    assertThrows(NullPointerException.class, () -> new LprPrinter(LPR, null));
    assertThrows(NullPointerException.class, () -> new IppPrinter(IPP, null));
    assertThrows(NullPointerException.class, () -> new RawPrinter(null, PrintSettings.DEFAULT));
    assertThrows(NullPointerException.class, () -> new LprPrinter(null, PrintSettings.DEFAULT));
    assertThrows(NullPointerException.class, () -> new IppPrinter(null, PrintSettings.DEFAULT));
  }

  @Test
  void ほかの送り方の送り先は作るときに断る() {
    assertThrows(IllegalArgumentException.class, () -> new RawPrinter(LPR, PrintSettings.DEFAULT));
    assertThrows(IllegalArgumentException.class, () -> new RawPrinter(IPP, PrintSettings.DEFAULT));
    assertThrows(IllegalArgumentException.class, () -> new LprPrinter(RAW, PrintSettings.DEFAULT));
    assertThrows(IllegalArgumentException.class, () -> new LprPrinter(IPP, PrintSettings.DEFAULT));
    assertThrows(IllegalArgumentException.class, () -> new IppPrinter(RAW, PrintSettings.DEFAULT));
    assertThrows(IllegalArgumentException.class, () -> new IppPrinter(LPR, PrintSettings.DEFAULT));
  }
}
