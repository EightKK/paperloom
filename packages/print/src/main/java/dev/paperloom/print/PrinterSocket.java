package dev.paperloom.print;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.channels.UnresolvedAddressException;
import java.nio.channels.UnsupportedAddressTypeException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * プリンタへの TCP 接続。Raw と LPR が使う。
 *
 * <p>紙切れや紙づまりのプリンタは受信を止める。通常のブロッキングの書き込みはそのとき永久に戻らないので、
 * ノンブロッキングの {@link SocketChannel} と {@link Selector} で、接続・書き込み・読み取りのすべてに待ち時間の
 * 上限を付ける。時間切れは {@link SocketTimeoutException} で、それ以外の通信の失敗と区別できる。
 *
 * <p>1本の接続を1つのスレッドで使う。複数のスレッドから同時に使ってはいけない。
 */
final class PrinterSocket implements AutoCloseable {

  /** 送り終えた後に捨てる受信データを読む単位。プリンタの応答は小さいので、これで足りる。 */
  private static final int DISCARD_BUFFER_BYTES = 4096;

  /**
   * 1回の書き込みで渡す大きさの上限。JDK はヒープの配列を書くとき、渡した残りの全部をダイレクトバッファに写す
   * （そのバッファはスレッドが終わるまで残る）。文書を丸ごと渡すと文書の大きさのダイレクトメモリーを使い、
   * 遅い相手では書き込みのたびに残りの全部を写し直すので、区切って渡す。
   */
  private static final int WRITE_SLICE_BYTES = 64 * 1024;

  private final PrinterAddress address;
  private final SocketChannel channel;
  private final Selector selector;
  private final SelectionKey key;
  private final Duration stallTimeout;

  private PrinterSocket(PrinterAddress address, SocketChannel channel, Selector selector, Duration stallTimeout)
      throws IOException {
    this.address = address;
    this.channel = channel;
    this.selector = selector;
    this.key = channel.register(selector, 0);
    this.stallTimeout = stallTimeout;
  }

  /**
   * プリンタへ接続する。
   *
   * @throws PrintException 接続できない（拒否・時間切れ・名前が引けない・経路がない）。文書は送っていない
   */
  static PrinterSocket open(PrinterAddress address, PrintSettings settings) {
    SocketChannel channel = null;
    Selector selector = null;
    try {
      channel = SocketChannel.open();
      channel.configureBlocking(false);
      selector = Selector.open();
      PrinterSocket socket = new PrinterSocket(address, channel, selector, settings.responseTimeout());
      socket.connect(settings.connectTimeout());
      return socket;
    } catch (IOException | UnresolvedAddressException | UnsupportedAddressTypeException error) {
      closeQuietly(selector);
      closeQuietly(channel);
      throw new PrintException(
          PrintException.Reason.UNREACHABLE,
          false,
          address.uri() + " に接続できません。プリンタの電源とネットワーク、アドレスとポートを確かめてください",
          error);
    } catch (RuntimeException | Error error) {
      // 呼び出しの誤り（プログラムの誤り）は、プリンタに届かないことと取り違えないよう、そのまま投げる。
      closeQuietly(selector);
      closeQuietly(channel);
      throw error;
    }
  }

  private void connect(Duration timeout) throws IOException {
    InetSocketAddress target = new InetSocketAddress(address.host(), address.port());
    if (target.isUnresolved()) {
      throw new IOException("ホスト名を解決できません：" + address.host());
    }
    long deadline = deadlineAfter(timeout);
    if (channel.connect(target)) {
      return;
    }
    while (!channel.finishConnect()) {
      waitUntil(SelectionKey.OP_CONNECT, deadline);
    }
  }

  /**
   * 全部を書く。相手が一定時間（応答の待ち時間）1バイトも受け取らなければ止まったとみなす。送り終えるまでの
   * 合計の時間は制限しない（大きな文書を遅い回線で送れるように）。
   *
   * @throws SocketTimeoutException 相手が受け取らない
   * @throws IOException 接続が切れた
   */
  void write(byte[] data) throws IOException {
    ByteBuffer buffer = ByteBuffer.wrap(data);
    long deadline = deadlineAfter(stallTimeout);
    while (buffer.position() < data.length) {
      // 足し算が int を超えないよう、残りと比べてから足す。
      buffer.limit(buffer.position() + Math.min(WRITE_SLICE_BYTES, data.length - buffer.position()));
      if (channel.write(buffer) > 0) {
        deadline = deadlineAfter(stallTimeout);
      } else {
        waitUntil(SelectionKey.OP_WRITE, deadline);
      }
    }
  }

  /**
   * 1バイトを読む（LPR の確認）。
   *
   * @return 読んだ値（0〜255）。相手が接続を閉じていれば -1
   * @throws SocketTimeoutException 時間内に届かない
   */
  int readByte(Duration timeout) throws IOException {
    ByteBuffer one = ByteBuffer.allocate(1);
    long deadline = deadlineAfter(timeout);
    while (true) {
      int read = channel.read(one);
      if (read < 0) {
        return -1;
      }
      if (read > 0) {
        return one.get(0) & 0xff;
      }
      waitUntil(SelectionKey.OP_READ, deadline);
    }
  }

  /** こちらからの送信を終える（半閉じ）。相手には、文書がここで終わりだと伝わる。 */
  void finishOutput() throws IOException {
    channel.shutdownOutput();
  }

  /**
   * 相手が接続を閉じるまで、届くデータを捨てながら待つ。待ち時間は絶対の期限で、少しずつ送り続ける相手でも
   * 延びない。
   *
   * <p>閉じたとみなすのは、相手が送信の終わり（FIN）を返したときだけ。強制的に切られた（RST）ときは、相手が
   * 受け取ったデータを読まずに捨てたかもしれないので、閉じたことにはせず例外にする。
   *
   * @return 期限までに相手が閉じたか。期限までに閉じなければ false
   * @throws IOException 相手から切られた（RST など）
   */
  boolean awaitClose(Duration wait) throws IOException {
    ByteBuffer discard = ByteBuffer.allocate(DISCARD_BUFFER_BYTES);
    long deadline = deadlineAfter(wait);
    try {
      while (System.nanoTime() - deadline < 0) {
        discard.clear();
        int read = channel.read(discard);
        if (read < 0) {
          return true;
        }
        if (read == 0) {
          waitUntil(SelectionKey.OP_READ, deadline);
        }
      }
      return false;
    } catch (SocketTimeoutException timeout) {
      return false;
    }
  }

  /**
   * 通信の失敗を {@link PrintException} にする。時間切れは TIMEOUT、それ以外は CONNECTION_LOST。
   *
   * @param documentSent 文書を送り始めた後の失敗か
   * @param step 失敗した場面（「文書の送信」など。メッセージに入れる）
   */
  PrintException failure(IOException error, boolean documentSent, String step) {
    if (error instanceof SocketTimeoutException) {
      return new PrintException(
          PrintException.Reason.TIMEOUT,
          documentSent,
          address.uri() + " が「" + step + "」で時間内に応答しませんでした。紙切れ・紙づまり・カバーの開きなどで止まっていないか確かめてください",
          error);
    }
    return new PrintException(
        PrintException.Reason.CONNECTION_LOST,
        documentSent,
        address.uri() + " との接続が「" + step + "」の途中で切れました",
        error);
  }

  @Override
  public void close() {
    closeQuietly(selector);
    closeQuietly(channel);
  }

  /** 操作が進められるようになるまで待つ。期限を過ぎたら時間切れにする。戻った後は、呼び出し側が操作をやり直す。 */
  private void waitUntil(int operation, long deadline) throws IOException {
    long remaining = deadline - System.nanoTime();
    if (remaining <= 0) {
      throw new SocketTimeoutException("時間内に応答がありません");
    }
    if (Thread.currentThread().isInterrupted()) {
      // 中断されたままだと select がすぐ戻り続け、期限まで空回りする。
      throw new InterruptedIOException("通信が中断されました");
    }
    key.interestOps(operation);
    // 0 を渡すと無期限に待つので、1ミリ秒に満たない残りも1にする。
    selector.select(Math.max(1, TimeUnit.NANOSECONDS.toMillis(remaining)));
    selector.selectedKeys().clear();
  }

  private static long deadlineAfter(Duration timeout) {
    return System.nanoTime() + timeout.toNanos();
  }

  private static void closeQuietly(AutoCloseable closeable) {
    if (closeable == null) {
      return;
    }
    try {
      closeable.close();
    } catch (Exception ignored) {
      // 閉じるときの失敗は、呼び出し側が対処できないので、元の失敗を隠さないよう捨てる。
    }
  }
}
