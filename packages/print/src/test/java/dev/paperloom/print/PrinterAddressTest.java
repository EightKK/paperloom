package dev.paperloom.print;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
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

  @ParameterizedTest
  @ValueSource(
      strings = {
        "ipp://user:pw@printer.example/ipp/print",
        "ipps://user:pw@printer.example:443/ipp/print",
        "ipp://user:pw@printer.example/ipp print",
        "ftp://user:pw@printer.example/",
        "ipp://user:pw@/ipp/print",
        "ipp:user:pw@printer.example",
        "ipp://us@er:pw@printer.example/a@b",
      })
  void 誤りの説明にユーザ情報のパスワードを書かない(String uri) {
    IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> PrinterAddress.parse(uri));

    assertFalse(error.getMessage().contains("pw"), error.getMessage());
    assertFalse(error.getMessage().contains("user"), error.getMessage());
  }

  @Test
  void 誤りの説明に書く_URI_は切り詰め_制御文字を除く() {
    String uri = "lpd://printer.example/a\u001b[2Jb\n" + "x".repeat(10_000);

    IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> PrinterAddress.parse(uri));

    assertTrue(error.getMessage().length() < 500, String.valueOf(error.getMessage().length()));
    assertTrue(error.getMessage().contains("lpd://printer.example/a [2Jb "), error.getMessage());
    assertTrue(error.getMessage().codePoints().noneMatch(Character::isISOControl), error.getMessage());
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

  @ParameterizedTest
  @ValueSource(
      strings = {
        "ipp://printer.example",
        "ipp://printer.example:8631/printers/front",
        "ipps://printer.example/ipp/print",
        "IPP://Printer.Example./ipp/print",
        "ipp://10.0.0.5/ipp/print/",
        "ipp://printer.example/",
        "ipp://printer.example//double",
        "ipp://printer.example/a%20b/%E3%81%82",
        "ipp://printer.example/~u/!$&'()*+,;=:@",
        "ipp://[::1]/ipp/print",
        "ipp://[::ffff:10.0.0.5]:631/ipp/print",
        "ipp://[fe80::1%25eth0]/ipp/print",
        "socket://10.0.0.5",
        "socket://10.0.0.5:9101/",
        "socket://printer-1.example",
        "socket://[2001:db8::1]:9100",
        "lpd://10.0.0.5/queue_1.a-b",
        "lpd://10.0.0.5/a%2Eb",
        "lpd://printer.example:5150/q",
        "lpd://printer.example/...",
      })
  void 読める_URI_の送り先は_直接作っても同じで_uri_を読み直しても同じ(String uri) {
    PrinterAddress parsed = PrinterAddress.parse(uri);

    PrinterAddress built =
        new PrinterAddress(parsed.protocol(), parsed.host(), parsed.port(), parsed.path(), parsed.secure());

    assertEquals(parsed, built);
    assertEquals(parsed, PrinterAddress.parse(parsed.uri()));
    assertEquals(parsed.uri(), PrinterAddress.parse(parsed.uri()).uri());
  }

  @Test
  void 直接作るときも_ホストはホスト名かIPアドレスだけ() {
    List<String> hosts = List.of(
        "127.0.0.1:44101/other?", "127.0.0.1:44101", "host/path", "host?query", "host#fragment", "user@host",
        "user:pw@host", "host name", "host\n", "host\u0000", "::1", "[::1", "[::1]:631", "[::1]/x", "-host",
        "host_name", "例.jp");
    for (String host : hosts) {
      assertThrows(IllegalArgumentException.class,
          () -> new PrinterAddress(PrintProtocol.IPP, host, 631, "/ipp/print", false), host);
      assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.RAW, host, 9100, "", false), host);
      assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.LPR, host, 515, "q", false), host);
    }
  }

  @Test
  void 直接作るときも_LPR_のキューの名前を確かめる() {
    for (String queue : List.of("q\n\u0001evilqueue", "q\n", "q x", "a/b", "", ".", "..", "q?", "キュー")) {
      assertThrows(IllegalArgumentException.class,
          () -> new PrinterAddress(PrintProtocol.LPR, "h", 515, queue, false), queue);
    }
  }

  @Test
  void 直接作るときも_IPP_のパスを確かめる() {
    for (String path : List.of("", "ipp/print", "/ipp/print?x=1", "/ipp/print#top", "/ipp print", "/ipp\r\nX: y", "/a%zz")) {
      assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.IPP, "h", 631, path, false), path);
      assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.IPP, "h", 631, path, true), path);
    }
  }

  @Test
  void 直接作るときも_Raw_にはパスがない() {
    assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.RAW, "h", 9100, "/", false));
    assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.RAW, "h", 9100, "q", false));
  }

  @ParameterizedTest
  @ValueSource(strings = {"lpd://printer.example/.", "lpd://printer.example/.."})
  void LPR_のキューの名前に_ドットだけの名前は使えない(String uri) {
    assertThrows(IllegalArgumentException.class, () -> PrinterAddress.parse(uri));
  }

  @Test
  void ポートは65535まで() {
    assertEquals(65535, PrinterAddress.parse("socket://h:65535").port());
    assertThrows(IllegalArgumentException.class, () -> PrinterAddress.parse("socket://h:65536"));
    assertEquals(65535, new PrinterAddress(PrintProtocol.RAW, "h", 65535, "", false).port());
  }

  @Test
  void LPR_のキューの名前は64文字まで() {
    String longest = "q".repeat(64);
    assertEquals(longest, PrinterAddress.parse("lpd://h/" + longest).path());
    assertThrows(IllegalArgumentException.class, () -> PrinterAddress.parse("lpd://h/" + longest + "q"));
  }

  @Test
  void 直接作るときもポートと送り方を確かめる() {
    assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.RAW, "h", 0, "", false));
    assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.RAW, "h", 65536, "", false));
    assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.LPR, "h", 515, "q", true));
    assertThrows(IllegalArgumentException.class, () -> new PrinterAddress(PrintProtocol.RAW, "", 9100, "", false));
  }
}
