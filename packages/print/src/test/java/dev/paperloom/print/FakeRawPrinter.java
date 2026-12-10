package dev.paperloom.print;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** テスト用の偽のプリンタ（Raw）。127.0.0.1 の空きポートで待ち受け、受け取ったバイト列を記録する。 */
final class FakeRawPrinter implements AutoCloseable {

  /** 接続されたときの振る舞い。 */
  enum Behavior {
    /** 送信の終わり（半閉じ）まで読み、接続を閉じる。ふつうのプリンタ。 */
    RECEIVE_AND_CLOSE,
    /** 送信の終わりまで読むが、接続は閉じない。 */
    RECEIVE_AND_HOLD,
    /** 受け付けるだけで、何も読まない（紙切れで止まったプリンタ）。 */
    IGNORE,
    /**
     * 決めたバイト数を読んだところで、接続を強制的に切る（RST）。0 なら、データが届くのを待ってから、1バイトも
     * 読まずに切る（送り手の書き込みが終わった後に切られる場面を、バッファの大きさによらずに作るため）。
     */
    RESET_AFTER_BYTES
  }

  private static final int READ_CHUNK_BYTES = 8192;

  private final ServerSocket server;
  private final Behavior behavior;
  private final int resetAfterBytes;
  private final AtomicInteger connections = new AtomicInteger();
  private final List<Socket> sockets = new CopyOnWriteArrayList<>();
  private final CountDownLatch finished = new CountDownLatch(1);
  private final ByteArrayOutputStream received = new ByteArrayOutputStream();
  private volatile boolean endedWithHalfClose;
  private final Thread thread;

  FakeRawPrinter(Behavior behavior) throws IOException {
    this(behavior, 0, 0);
  }

  /**
   * @param receiveBufferBytes サーバの受信バッファの大きさ（0 なら既定）。小さくして、送り手の書き込みを詰まらせる
   * @param resetAfterBytes RESET_AFTER_BYTES で、何バイト読んだら切るか
   */
  FakeRawPrinter(Behavior behavior, int receiveBufferBytes, int resetAfterBytes) throws IOException {
    this.behavior = behavior;
    this.resetAfterBytes = resetAfterBytes;
    this.server = new ServerSocket();
    if (receiveBufferBytes > 0) {
      server.setReceiveBufferSize(receiveBufferBytes);
    }
    server.bind(new java.net.InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
    this.thread = Thread.ofPlatform().daemon().name("fake-raw-printer").start(this::serve);
  }

  String uri() {
    return "socket://127.0.0.1:" + server.getLocalPort();
  }

  int port() {
    return server.getLocalPort();
  }

  int connections() {
    return connections.get();
  }

  /**
   * 送信の終わりが、送り手の半閉じ（送り手はまだ読める）で届いたか。送り手が接続を閉じきってから届いたのなら false。
   * RECEIVE_AND_CLOSE で、{@link #awaitReceived()} の後に読む。
   */
  boolean endedWithHalfClose() {
    return endedWithHalfClose;
  }

  /** 1つ目の接続の読み取りが終わるまで待って、受け取ったバイト列を返す。 */
  byte[] awaitReceived() throws InterruptedException {
    if (!finished.await(5, TimeUnit.SECONDS)) {
      throw new AssertionError("偽のプリンタが、送信の終わりを受け取れませんでした");
    }
    synchronized (received) {
      return received.toByteArray();
    }
  }

  private void serve() {
    try {
      Socket socket = server.accept();
      sockets.add(socket);
      connections.incrementAndGet();
      handle(socket);
    } catch (IOException closed) {
      // close() で待ち受けを止めたとき。
    } finally {
      finished.countDown();
    }
  }

  private void handle(Socket socket) throws IOException {
    if (behavior == Behavior.IGNORE) {
      awaitClose(socket);
      return;
    }
    InputStream in = socket.getInputStream();
    if (behavior == Behavior.RESET_AFTER_BYTES && resetAfterBytes == 0) {
      awaitAvailable(in);
      reset(socket);
      return;
    }
    byte[] buffer = new byte[READ_CHUNK_BYTES];
    int read;
    while ((read = in.read(buffer)) >= 0) {
      synchronized (received) {
        received.write(buffer, 0, read);
      }
      if (behavior == Behavior.RESET_AFTER_BYTES && received.size() >= resetAfterBytes) {
        reset(socket);
        return;
      }
    }
    if (behavior == Behavior.RECEIVE_AND_CLOSE) {
      endedWithHalfClose = peerStillReading(socket);
      finished.countDown();
      socket.close();
      return;
    }
    finished.countDown();
    awaitClose(socket);
  }

  /**
   * 送信の終わりを受けた後も、送り手がまだ受け取れるか。送り手が閉じきっていれば、1バイト目の書き込みに RST が返り、
   * 少し後の書き込みが失敗する。半閉じなら、送り手は届いたものを読んで捨てるので、書き込みは失敗しない。
   */
  private static boolean peerStillReading(Socket socket) {
    try {
      OutputStream out = socket.getOutputStream();
      out.write(0);
      out.flush();
      Thread.sleep(50);
      out.write(0);
      out.flush();
      return true;
    } catch (IOException closed) {
      return false;
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      return false;
    }
  }

  /** 読まずに、受信バッファにデータが届くまで待つ。 */
  private static void awaitAvailable(InputStream in) throws IOException {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (in.available() == 0) {
      if (System.nanoTime() - deadline > 0) {
        throw new IOException("データが届きません");
      }
      Thread.onSpinWait();
    }
  }

  /** 接続を強制的に切る（RST）。 */
  private static void reset(Socket socket) throws IOException {
    socket.setSoLinger(true, 0);
    socket.close();
  }

  /** 相手が閉じるまで、読まずに待つ。 */
  private static void awaitClose(Socket socket) throws IOException {
    try {
      socket.getInputStream().read();
    } catch (IOException closed) {
      // 閉じられた。
    }
  }

  @Override
  public void close() throws IOException {
    server.close();
    for (Socket socket : sockets) {
      socket.close();
    }
    try {
      thread.join(2000);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }
}
