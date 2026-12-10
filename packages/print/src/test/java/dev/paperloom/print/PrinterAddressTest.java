package dev.paperloom.print;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** プリンタの URI の読み方。 */
class PrinterAddressTest {

  @Test
  void ippは631番とプリンタの標準のパス() {
    PrinterAddress address = PrinterAddress.parse("ipp://printer.example");
    assertEquals(PrintProtocol.IPP, address.protocol());
    assertEquals("printer.example", address.host());
    assertEquals(631, address.port());
    assertEquals("/ipp/print", address.path());
    assertFalse(address.secure());
  }

  @Test
  void ippのポートとパスは書いたとおり() {
    PrinterAddress address = PrinterAddress.parse("ipp://10.0.0.5:8631/printers/front");
    assertEquals(8631, address.port());
    assertEquals("/printers/front", address.path());
  }

  @Test
  void ippsはTLSでつなぐ() {
    PrinterAddress address = PrinterAddress.parse("ipps://printer.example/ipp/print");
    assertEquals(PrintProtocol.IPP, address.protocol());
    assertTrue(address.secure());
    assertEquals(631, address.port());
    assertEquals("ipps://printer.example:631/ipp/print", address.uri());
  }

  @Test
  void socketは9100番でパスがない() {
    PrinterAddress address = PrinterAddress.parse("socket://10.0.0.5");
    assertEquals(PrintProtocol.RAW, address.protocol());
    assertEquals(9100, address.port());
    assertEquals("", address.path());
    assertEquals(9101, PrinterAddress.parse("socket://10.0.0.5:9101/").port());
  }

  @Test
  void lpdは515番でキューの名前を持つ() {
    PrinterAddress address = PrinterAddress.parse("lpd://10.0.0.5/queue_1.a-b");
    assertEquals(PrintProtocol.LPR, address.protocol());
    assertEquals(515, address.port());
    assertEquals("queue_1.a-b", address.path());
    assertEquals(5150, PrinterAddress.parse("lpd://10.0.0.5:5150/q").port());
  }

  @Test
  void 送り方は大文字でも読める() {
    assertEquals(PrintProtocol.RAW, PrinterAddress.parse("SOCKET://host").protocol());
    assertEquals(PrintProtocol.IPP, PrinterAddress.parse("IPP://host").protocol());
    assertTrue(PrinterAddress.parse("IPPS://host").secure());
  }

  @Test
  void IPv6のアドレスは角括弧つきで読める() {
    PrinterAddress address = PrinterAddress.parse("socket://[2001:db8::1]:9100");
    assertEquals("[2001:db8::1]", address.host());
    assertEquals(9100, address.port());
    assertEquals("socket://[2001:db8::1]:9100", address.uri());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "ipp://printer.example:631/ipp/print",
        "ipps://printer.example:443/ipp/print",
        "socket://10.0.0.5:9100",
        "lpd://10.0.0.5:515/queue1",
        "ipp://[::1]:631/ipp/print"
      })
  void uriは読み直しても同じ(String uri) {
    PrinterAddress address = PrinterAddress.parse(uri);
    assertEquals(uri, address.uri());
    assertEquals(address, PrinterAddress.parse(address.uri()));
    assertEquals(uri, address.toString());
  }

  @Test
  void 前後の空白は無視する() {
    assertEquals(9100, PrinterAddress.parse("  socket://host \n").port());
  }

  @Test
  void nullは断る() {
    assertThrows(IllegalArgumentException.class, () -> PrinterAddress.parse(null));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "printer.example",
        "http://printer.example/",
        "ftp://printer.example",
        "ipp:///ipp/print",
        "ipp://user@printer.example/ipp/print",
        "ipp://user:pw@printer.example/ipp/print",
        "ipp://printer.example/ipp/print?job=1",
        "ipp://printer.example/ipp/print#top",
        "socket://printer.example/queue",
        "lpd://printer.example",
        "lpd://printer.example/",
        "lpd://printer.example/a%0Ab",
        "lpd://printer.example/a%20b",
        "lpd://printer.example/a/b",
        "socket://printer.example:0",
        "socket://printer.example:70000",
        "ipp://printer.example:0/ipp/print",
        "ipp://printer example/ipp/print"
      })
  void 誤った_URI_は断る(String uri) {
    IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> PrinterAddress.parse(uri));
    assertFalse(error.getMessage().isBlank());
  }

  @Test
  void 直接作るときもポートと送り方を確かめる() {
    assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.RAW, "h", 0, "", false));
    assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.RAW, "h", 65536, "", false));
    assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.LPR, "h", 515, "q", true));
    assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.RAW, "", 9100, "", false));
  }
}
