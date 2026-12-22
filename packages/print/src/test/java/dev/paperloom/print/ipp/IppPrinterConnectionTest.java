package dev.paperloom.print.ipp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.print.FullBacklogPort;
import dev.paperloom.print.IppPrinter;
import dev.paperloom.print.PrintDocument;
import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintException.Reason;
import dev.paperloom.print.PrintSettings;
import dev.paperloom.print.PrinterAddress;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * IppPrinter の、HTTP の途中で接続が切れる失敗。HTTP のサーバ（FakeIppPrinter）では作れない切れ方を、TCP の上で
 * HTTP を手で話す偽のプリンタで作る。
 */
class IppPrinterConnectionTest {

  /** 送っている途中で切られるよう、ソケットのバッファに収まらない大きさにする。 */
  private static final PrintDocument LARGE = PrintDocument.pdf(new byte[8 * 1024 * 1024]);

  private RawHttpPrinter server;

  @AfterEach
  void stop() throws IOException {
    if (server != null) {
      server.close();
    }
  }

  @Test
  void 文書を送っている途中で切られたら_CONNECTION_LOST_で文書は送った扱い() throws IOException {
    server = new RawHttpPrinter(RawHttpPrinter::resetAfterPartOfBody);
    IppPrinter printer = new IppPrinter(server.address(), IppPrinterPrintTest.SETTINGS);

    PrintException print = assertThrows(PrintException.class, () -> printer.print(LARGE));

    assertEquals(Reason.CONNECTION_LOST, print.reason(), String.valueOf(print.getCause()));
    assertTrue(print.documentSent());
    assertEquals(1, server.connections(), "送り直していない");
  }

  @Test
  void 問い合わせを送っている途中で切られたら_CONNECTION_LOST_で文書は送っていない() throws IOException {
    server = new RawHttpPrinter(RawHttpPrinter::resetAfterPartOfBody);
    IppPrinter printer = new IppPrinter(server.address(), IppPrinterPrintTest.SETTINGS);

    PrintException status = assertThrows(PrintException.class, printer::status);

    assertEquals(Reason.CONNECTION_LOST, status.reason(), String.valueOf(status.getCause()));
    assertFalse(status.documentSent());
  }

  @Test
  void 応答の本文が途中で切れたら_CONNECTION_LOST_で_Print_Job_なら文書は送った扱い() throws IOException {
    server = new RawHttpPrinter(RawHttpPrinter::truncatedResponse);
    IppPrinter printer = new IppPrinter(server.address(), IppPrinterPrintTest.SETTINGS);

    PrintException print = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));
    PrintException status = assertThrows(PrintException.class, printer::status);

    assertEquals(Reason.CONNECTION_LOST, print.reason(), String.valueOf(print.getCause()));
    assertTrue(print.documentSent());
    assertEquals(Reason.CONNECTION_LOST, status.reason(), String.valueOf(status.getCause()));
    assertFalse(status.documentSent());
  }

  @Test
  void 応答の待ち時間のほうが短くても_接続の待ち時間まで接続を待つ() throws IOException {
    try (FullBacklogPort full = new FullBacklogPort()) {
      assumeTrue(full.isStuck(), "受け入れ待ちの列が埋まっても接続が待たされない環境");
      IppPrinter printer = new IppPrinter(
          PrinterAddress.parse("ipp://127.0.0.1:" + full.port() + "/ipp/print"),
          PrintSettings.builder().connectTimeout(Duration.ofMillis(1500)).responseTimeout(Duration.ofMillis(200)).build());

      long start = System.nanoTime();
      PrintException error = assertThrows(PrintException.class, () -> printer.print(IppPrinterPrintTest.PDF));
      Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

      assertEquals(Reason.UNREACHABLE, error.reason());
      assertFalse(error.documentSent());
      assertTrue(elapsed.compareTo(Duration.ofMillis(1400)) > 0, "接続を " + elapsed + " であきらめた");
    }
  }

  /** 127.0.0.1 の空きポートで受け、接続ごとに決めた振る舞いをする、HTTP を手で話す偽のプリンタ。 */
  private static final class RawHttpPrinter implements AutoCloseable {

    /** 接続ごとの振る舞い。 */
    interface Handler {
      void handle(Socket socket) throws IOException;
    }

    private final ServerSocket listener = new ServerSocket();
    private final Handler handler;
    private final AtomicInteger connections = new AtomicInteger();
    private final List<Socket> sockets = new CopyOnWriteArrayList<>();

    RawHttpPrinter(Handler handler) throws IOException {
      this.handler = handler;
      listener.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
      Thread.ofPlatform().daemon().name("raw-http-printer").start(this::serve);
    }

    PrinterAddress address() {
      return PrinterAddress.parse("ipp://127.0.0.1:" + listener.getLocalPort() + "/ipp/print");
    }

    int connections() {
      return connections.get();
    }

    private void serve() {
      try {
        while (true) {
          Socket socket = listener.accept();
          sockets.add(socket);
          connections.incrementAndGet();
          Thread.ofPlatform().daemon().start(() -> {
            try {
              handler.handle(socket);
            } catch (IOException closed) {
              // クライアントが先に閉じた。
            }
          });
        }
      } catch (IOException closed) {
        // close() で待ち受けを止めた。
      }
    }

    /** 要求のヘッダと、本文の一部（半分、多くても 1000 バイト）を読んで、接続を強制的に切る（RST）。 */
    static void resetAfterPartOfBody(Socket socket) throws IOException {
      InputStream in = socket.getInputStream();
      int length = contentLength(readHeaders(in));
      in.readNBytes(Math.min(length / 2, 1000));
      socket.setSoLinger(true, 0);
      socket.close();
    }

    /** 要求を全部読み、本文の長さを 100 バイトと伝えて 10 バイトだけ送り、接続を閉じる。 */
    static void truncatedResponse(Socket socket) throws IOException {
      InputStream in = socket.getInputStream();
      in.readNBytes(contentLength(readHeaders(in)));
      OutputStream out = socket.getOutputStream();
      out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/ipp\r\nContent-Length: 100\r\n\r\n")
          .getBytes(StandardCharsets.US_ASCII));
      out.write(new byte[] {2, 0, 0, 0, 0, 0, 0, 1, 1, 3});
      out.flush();
      socket.close();
    }

    private static String readHeaders(InputStream in) throws IOException {
      ByteArrayOutputStream headers = new ByteArrayOutputStream();
      int matched = 0;
      byte[] end = "\r\n\r\n".getBytes(StandardCharsets.US_ASCII);
      while (matched < end.length) {
        int next = in.read();
        if (next < 0) {
          throw new IOException("ヘッダの途中で閉じられた");
        }
        headers.write(next);
        matched = next == end[matched] ? matched + 1 : (next == end[0] ? 1 : 0);
      }
      return headers.toString(StandardCharsets.US_ASCII);
    }

    private static int contentLength(String headers) {
      return headers.lines()
          .filter(line -> line.toLowerCase(Locale.ROOT).startsWith("content-length:"))
          .map(line -> Integer.parseInt(line.substring(line.indexOf(':') + 1).trim()))
          .findFirst()
          .orElseThrow(() -> new AssertionError("Content-Length がない：" + headers));
    }

    @Override
    public void close() throws IOException {
      listener.close();
      for (Socket socket : sockets) {
        socket.close();
      }
    }
  }
}
