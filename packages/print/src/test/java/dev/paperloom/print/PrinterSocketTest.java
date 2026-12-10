package dev.paperloom.print;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 待ち時間つきの接続。送り手の都合ではなく、相手の振る舞い（黙る・閉じる・少しずつ送る）で確かめる。 */
class PrinterSocketTest {

  /** 遅い CI でも時間切れにならない設定。時間切れを確かめるテストは、短い待ち時間をそれぞれ渡す。 */
  private static final PrintSettings FAST =
      PrintSettings.builder().connectTimeout(Duration.ofSeconds(10)).responseTimeout(Duration.ofSeconds(5)).build();

  private ServerSocket server;
  private volatile Socket accepted;
  private volatile boolean trickling;

  @BeforeEach
  void 待ち受ける() throws IOException {
    server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
  }

  @AfterEach
  void 閉じる() throws IOException {
    trickling = false;
    if (accepted != null) {
      accepted.close();
    }
    server.close();
  }

  private PrinterSocket open() {
    PrinterAddress address = PrinterAddress.parse("socket://127.0.0.1:" + server.getLocalPort());
    return PrinterSocket.open(address, FAST);
  }

  private Socket accept() throws IOException {
    accepted = server.accept();
    return accepted;
  }

  @Test
  void 呼び出しの誤りは到達できないことにせず_そのまま投げる() {
    PrinterAddress address = PrinterAddress.parse("socket://127.0.0.1:" + server.getLocalPort());

    assertThrows(NullPointerException.class, () -> PrinterSocket.open(address, null));
  }

  @Test
  void 黙っている相手の1バイトは時間切れ() throws Exception {
    try (PrinterSocket socket = open()) {
      accept();
      assertThrows(SocketTimeoutException.class, () -> socket.readByte(Duration.ofMillis(100)));
    }
  }

  @Test
  void 閉じた相手の1バイトは終わりとして区別できる() throws Exception {
    try (PrinterSocket socket = open()) {
      accept().close();
      assertEquals(-1, socket.readByte(Duration.ofSeconds(5)));
    }
  }

  @Test
  void 届いた1バイトを読める() throws Exception {
    try (PrinterSocket socket = open()) {
      OutputStream out = accept().getOutputStream();
      out.write(0xfe);
      out.flush();
      assertEquals(0xfe, socket.readByte(Duration.ofSeconds(5)));
    }
  }

  @Test
  void 少しずつ送り続ける相手でも_閉じるのを待つ時間は延びない() throws Exception {
    try (PrinterSocket socket = open()) {
      Socket peer = accept();
      trickling = true;
      Thread.ofPlatform().daemon().start(() -> trickle(peer));

      long start = System.nanoTime();
      boolean closed = socket.awaitClose(Duration.ofMillis(300));
      Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

      assertFalse(closed);
      assertTrue(elapsed.compareTo(Duration.ofSeconds(2)) < 0, "期限で戻るはず：" + elapsed);
    }
  }

  @Test
  void 相手が閉じれば閉じるのを待つ処理はすぐ戻る() throws Exception {
    try (PrinterSocket socket = open()) {
      accept().close();
      assertTrue(socket.awaitClose(Duration.ofSeconds(5)));
    }
  }

  @Test
  void 相手から強制的に切られたら_閉じたとはみなさず例外にする() throws Exception {
    try (PrinterSocket socket = open()) {
      Socket peer = accept();
      socket.write(new byte[] {1, 2, 3});
      socket.finishOutput();
      peer.setSoLinger(true, 0);
      peer.close();
      assertThrows(IOException.class, () -> socket.awaitClose(Duration.ofSeconds(5)));
    }
  }

  @Test
  void 自分の側を閉じた後も_相手が閉じるまで読める() throws Exception {
    try (PrinterSocket socket = open()) {
      Socket peer = accept();
      socket.write(new byte[] {1, 2, 3});
      socket.finishOutput();
      assertEquals(3, peer.getInputStream().readAllBytes().length, "相手は送信の終わりまで読めた");
      peer.close();
      assertTrue(socket.awaitClose(Duration.ofSeconds(5)));
    }
  }

  @Test
  void 大きな文書を書いても_文書の大きさのダイレクトメモリーを使わない() throws Exception {
    // JDK はヒープの配列を書くとき、書く残りの全部をスレッドごとのダイレクトバッファに写し、そのバッファをスレッドが
    // 終わるまで持ち続ける。それが文書の大きさになっていないことを、新しいスレッドで書き、そのスレッドが終わる前に
    // ダイレクトメモリーの増え方を見て確かめる。
    int documentBytes = 32 * 1024 * 1024;
    BufferPoolMXBean direct = ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class).stream()
        .filter(pool -> pool.getName().equals("direct"))
        .findFirst()
        .orElseThrow();
    try (PrinterSocket socket = open()) {
      Socket peer = accept();
      Thread drain = Thread.ofPlatform().daemon().start(() -> drain(peer));
      long before = direct.getMemoryUsed();
      AtomicReference<Throwable> failure = new AtomicReference<>();
      AtomicLong grown = new AtomicLong(-1);
      Thread writer = Thread.ofPlatform().start(() -> {
        try {
          socket.write(new byte[documentBytes]);
          grown.set(direct.getMemoryUsed() - before);
        } catch (Throwable error) {
          failure.set(error);
        }
      });
      writer.join(Duration.ofSeconds(30));

      assertFalse(writer.isAlive(), "書き終わらない");
      assertNull(failure.get());
      assertTrue(grown.get() >= 0, "書き終えていない");
      assertTrue(grown.get() < documentBytes / 8, "ダイレクトメモリーが " + grown.get() + " バイト増えた");
      socket.finishOutput();
      drain.join(Duration.ofSeconds(10));
    }
  }

  @Test
  void 少しずつでも受け取り続ける相手には_受け取りが止まる時間の上限を超えても書き終える() throws Exception {
    // 受け取りが止まったとみなす時間（応答の待ち時間）は、書き込みが進むたびに数え直す。送り終えるまでの合計の
    // 時間ではない。ソケットのバッファ（数 MiB）に収まらない文書を、ゆっくり読む相手へ書き、合計ではこの時間より
    // 長くかかるようにする。
    Duration stall = Duration.ofMillis(300);
    PrintSettings settings =
        PrintSettings.builder().connectTimeout(Duration.ofSeconds(10)).responseTimeout(stall).build();
    PrinterAddress address = PrinterAddress.parse("socket://127.0.0.1:" + server.getLocalPort());
    try (PrinterSocket socket = PrinterSocket.open(address, settings)) {
      Socket peer = accept();
      Thread reader = Thread.ofPlatform().daemon().start(() -> readSlowly(peer));

      long start = System.nanoTime();
      socket.write(new byte[32 * 1024 * 1024]);
      Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
      socket.finishOutput();
      reader.join(Duration.ofSeconds(30));

      assertTrue(elapsed.compareTo(stall) > 0, "合計の時間が短すぎて確かめられない：" + elapsed);
    }
  }

  @Test
  void 接続は接続の待ち時間であきらめ_応答の待ち時間までは待たない() throws Exception {
    // 受け入れ待ちの列（backlog）が埋まった相手には、Linux では SYN が捨てられて接続が終わらない。これで
    // 「つながらない相手」をループバックだけで作る。作れない環境（拒否がすぐ返る OS）では確かめられないので飛ばす。
    List<Socket> fillers = new ArrayList<>();
    try (ServerSocket full = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      boolean pending = false;
      for (int i = 0; i < 16 && !pending; i++) {
        Socket filler = new Socket();
        fillers.add(filler);
        try {
          filler.connect(full.getLocalSocketAddress(), 200);
        } catch (SocketTimeoutException stuck) {
          pending = true;
        } catch (IOException refused) {
          break;
        }
      }
      assumeTrue(pending, "受け入れ待ちの列が埋まっても接続が待たされない環境");
      PrintSettings settings = PrintSettings.builder()
          .connectTimeout(Duration.ofMillis(300))
          .responseTimeout(Duration.ofSeconds(30))
          .build();
      PrinterAddress address = PrinterAddress.parse("socket://127.0.0.1:" + full.getLocalPort());

      long start = System.nanoTime();
      PrintException error = assertThrows(PrintException.class, () -> PrinterSocket.open(address, settings));
      Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

      assertEquals(PrintException.Reason.UNREACHABLE, error.reason());
      assertFalse(error.documentSent());
      // 応答の待ち時間（30 秒）で待てばここを超える。遅い CI でも余裕のある上限にする。
      assertTrue(elapsed.compareTo(Duration.ofSeconds(10)) < 0, "接続を " + elapsed + " 待った");
    } finally {
      for (Socket filler : fillers) {
        filler.close();
      }
    }
  }

  /** 64 KiB まで読んでは、5 ミリ秒休む。 */
  private static void readSlowly(Socket peer) {
    try {
      InputStream in = peer.getInputStream();
      byte[] buffer = new byte[64 * 1024];
      while (in.read(buffer) >= 0) {
        Thread.sleep(5);
      }
    } catch (IOException | InterruptedException closed) {
      // テストが終わって閉じられた。
    }
  }

  private static void drain(Socket peer) {
    try {
      peer.getInputStream().transferTo(OutputStream.nullOutputStream());
    } catch (IOException closed) {
      // テストが終わって閉じられた。
    }
  }

  private void trickle(Socket peer) {
    try {
      OutputStream out = peer.getOutputStream();
      while (trickling) {
        out.write(1);
        out.flush();
        Thread.sleep(10);
      }
    } catch (IOException | InterruptedException stopped) {
      // テストが終わって閉じられた。
    }
  }
}
