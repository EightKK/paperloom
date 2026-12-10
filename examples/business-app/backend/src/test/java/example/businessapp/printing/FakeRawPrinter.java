package example.businessapp.printing;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * テストの中に立てる、Raw（ポート 9100 の代わり）の模擬のプリンタ。接続ごとに、相手が送り終えるまで読み、
 * 受け取ったバイト列を記録してから接続を閉じる（実機と同じく、読み終えてから閉じる）。
 *
 * <p>状態の問い合わせのように何も送らずに閉じた接続は、記録しない。
 */
final class FakeRawPrinter implements AutoCloseable {

  private final ServerSocket server;
  private final BlockingQueue<byte[]> received = new LinkedBlockingQueue<>();
  private final Thread acceptor;

  private FakeRawPrinter(ServerSocket server) {
    this.server = server;
    this.acceptor = Thread.ofVirtual().start(this::acceptAll);
  }

  /** 127.0.0.1 の空いているポートで待ち受ける。 */
  static FakeRawPrinter start() {
    try {
      return new FakeRawPrinter(new ServerSocket(0, 0, InetAddress.getLoopbackAddress()));
    } catch (IOException error) {
      throw new IllegalStateException("模擬のプリンタを起動できません", error);
    }
  }

  /** 送り先の URI。 */
  String uri() {
    return "socket://127.0.0.1:" + server.getLocalPort();
  }

  /** 受け取った文書を1つ取り出す。時間内に届かなければ null。 */
  byte[] next(long timeout, TimeUnit unit) throws InterruptedException {
    return received.poll(timeout, unit);
  }

  /** まだ取り出していない文書を捨てる。テストごとに、前のテストで届いたものを混ぜないため。 */
  void clear() {
    received.clear();
  }

  /** まだ取り出していない文書があるか。 */
  boolean hasReceived() {
    return !received.isEmpty();
  }

  private void acceptAll() {
    while (!server.isClosed()) {
      try {
        Socket socket = server.accept();
        Thread.ofVirtual().start(() -> receive(socket));
      } catch (SocketException closed) {
        return;
      } catch (IOException error) {
        throw new IllegalStateException(error);
      }
    }
  }

  private void receive(Socket socket) {
    try (socket; InputStream input = socket.getInputStream()) {
      byte[] data = input.readAllBytes();
      if (data.length > 0) {
        received.add(data);
      }
    } catch (IOException error) {
      // 送る側が途中で切ったときは、何も記録しない。
    }
  }

  @Override
  public void close() throws IOException {
    server.close();
    acceptor.interrupt();
  }

  /**
   * 何も待ち受けていないポート（つながらないプリンタの代わり）を押さえたソケット。使い終えたら閉じる。
   *
   * <p>「一度開いて閉じたポート」を使うと、接続するまでのあいだにほかのプロセスがそのポートで待ち受けたり、
   * 接続元のポートに同じ番号が選ばれて自分自身につながったりして、まれに接続できてしまう。待ち受けずに
   * bind だけしたソケットを持ち続ければ、そのポートはほかに使われず、接続は必ず断られる。
   */
  static Socket reserveClosedPort() {
    Socket holder = new Socket();
    try {
      holder.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
      return holder;
    } catch (IOException error) {
      throw new IllegalStateException(error);
    }
  }
}
