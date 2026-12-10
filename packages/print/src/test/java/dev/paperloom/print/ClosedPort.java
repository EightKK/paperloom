package dev.paperloom.print;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * 何も待ち受けていないポート（電源の入っていないプリンタの代わり）。閉じるまで、そのポートを押さえておく。
 *
 * <p>「一度開いて閉じたポート」を使うと、接続するまでのあいだにほかのプロセスがそのポートで待ち受けたり、
 * 接続元のポートに同じ番号が選ばれて自分自身につながったりして、まれに接続できてしまう。待ち受けずに
 * bind だけしたソケットを持ち続ければ、そのポートはほかに使われず、接続は必ず断られる。
 */
public final class ClosedPort implements AutoCloseable {

  private final Socket holder = new Socket();

  public ClosedPort() {
    try {
      holder.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  /** 127.0.0.1 の、接続が断られるポートの番号。 */
  public int port() {
    return holder.getLocalPort();
  }

  @Override
  public void close() throws IOException {
    holder.close();
  }
}
