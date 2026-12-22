package dev.paperloom.print;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;

/**
 * 接続しようとしても、いつまでもつながらない 127.0.0.1 のポート。受け入れ待ちの列（backlog）が埋まった相手には、
 * Linux では SYN が捨てられて接続が終わらない。これで「つながらない相手」をループバックだけで作る。
 */
public final class FullBacklogPort implements AutoCloseable {

  private static final int MAX_FILLERS = 16;
  private static final int FILL_TIMEOUT_MILLIS = 200;

  private final ServerSocket listener;
  private final List<Socket> fillers = new ArrayList<>();
  private final boolean stuck;

  public FullBacklogPort() throws IOException {
    listener = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
    stuck = fill();
  }

  private boolean fill() {
    for (int count = 0; count < MAX_FILLERS; count++) {
      Socket filler = new Socket();
      fillers.add(filler);
      try {
        filler.connect(listener.getLocalSocketAddress(), FILL_TIMEOUT_MILLIS);
      } catch (SocketTimeoutException pending) {
        return true;
      } catch (IOException refused) {
        return false;
      }
    }
    return false;
  }

  /** 接続が待たされる状態を作れたか。拒否がすぐ返る OS では作れないので、false ならテストを飛ばす。 */
  public boolean isStuck() {
    return stuck;
  }

  public int port() {
    return listener.getLocalPort();
  }

  @Override
  public void close() throws IOException {
    for (Socket filler : fillers) {
      filler.close();
    }
    listener.close();
  }
}
