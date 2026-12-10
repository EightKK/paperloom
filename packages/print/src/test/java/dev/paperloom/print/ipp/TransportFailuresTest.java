package dev.paperloom.print.ipp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintException.Reason;
import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import org.junit.jupiter.api.Test;

/** 送受信の例外の分け方。実際の通信では作りにくい例外（接続の時間切れなど）を直接渡して確かめる。 */
class TransportFailuresTest {

  private static final String URI = "ipp://printer.example:631/ipp/print";

  @Test
  void 接続の時間切れは_到達できないで_文書は送っていない() {
    // HttpConnectTimeoutException は HttpTimeoutException の一種なので、応答の時間切れと取り違えやすい。
    PrintException error =
        TransportFailures.of(new IOException(new HttpConnectTimeoutException("connect timed out")), true, URI);

    assertEquals(Reason.UNREACHABLE, error.reason());
    assertFalse(error.documentSent());
  }

  @Test
  void 応答の時間切れは_TIMEOUT_で_文書を付けていれば送った扱い() {
    PrintException error = TransportFailures.of(new HttpTimeoutException("request timed out"), true, URI);

    assertEquals(Reason.TIMEOUT, error.reason());
    assertTrue(error.documentSent());
  }

  @Test
  void 接続を断られたのは_到達できない() {
    PrintException error = TransportFailures.of(new ConnectException("refused"), true, URI);

    assertEquals(Reason.UNREACHABLE, error.reason());
    assertFalse(error.documentSent());
  }
}
