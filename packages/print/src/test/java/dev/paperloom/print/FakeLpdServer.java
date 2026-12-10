package dev.paperloom.print;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * テスト用の偽の LPD サーバ（RFC 1179 の「ジョブの受信」）。受け取った命令・制御ファイル・データを記録し、
 * 指定した段階で、断る・黙る・接続を切る。
 */
final class FakeLpdServer implements AutoCloseable {

  /** 確認（ACK）を返す段階。順に、キュー・制御ファイルの予告・制御ファイル・データの予告・データ。 */
  static final int STEP_QUEUE = 1;

  static final int STEP_CONTROL_HEADER = 2;
  static final int STEP_CONTROL_FILE = 3;
  static final int STEP_DATA_HEADER = 4;
  static final int STEP_DATA_FILE = 5;

  /** 指定した段階での振る舞い。 */
  enum Fault {
    /** 何もしない（すべて受け付ける）。 */
    NONE,
    /** 0 以外の確認を返す（断る）。 */
    NAK,
    /** 確認を返さず、黙る。 */
    SILENT,
    /** 確認を返さず、接続を閉じる。 */
    EOF,
    /** 確認（0）を返してから、接続を強制的に切る（RST）。 */
    ACK_THEN_RESET
  }

  private static final int NAK_VALUE = 1;

  private final ServerSocket server;
  private final Fault fault;
  private final int faultStep;
  private final CountDownLatch finished = new CountDownLatch(1);
  private final AtomicInteger connections = new AtomicInteger();
  private volatile Socket socket;

  private volatile String queueLine;
  private volatile String controlHeader;
  private volatile byte[] controlFile;
  private volatile String dataHeader;
  private volatile byte[] data;
  private final Thread thread;

  FakeLpdServer() throws IOException {
    this(Fault.NONE, 0);
  }

  FakeLpdServer(Fault fault, int faultStep) throws IOException {
    this.fault = fault;
    this.faultStep = faultStep;
    this.server = new ServerSocket();
    server.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
    this.thread = Thread.ofPlatform().daemon().name("fake-lpd").start(this::serve);
  }

  /** キュー名つきの URI。 */
  String uri(String queue) {
    return "lpd://127.0.0.1:" + server.getLocalPort() + "/" + queue;
  }

  int port() {
    return server.getLocalPort();
  }

  int connections() {
    return connections.get();
  }

  /** 接続が終わる（クライアントが閉じる、または偽のサーバが閉じる）まで待つ。記録を読む前に呼ぶ。 */
  FakeLpdServer awaitFinished() throws InterruptedException {
    if (!finished.await(5, TimeUnit.SECONDS)) {
      throw new AssertionError("偽の LPD サーバの接続が終わりません");
    }
    return this;
  }

  /** 受け取った最初の行（{@code 0x02 キュー LF}）。LF は含まない。 */
  String queueLine() {
    return queueLine;
  }

  /** 制御ファイルの予告の行（{@code 0x02 長さ cfA… LF}）。LF は含まない。 */
  String controlHeader() {
    return controlHeader;
  }

  /** 制御ファイルの中身（最後の 0 は含まない）。 */
  String controlFile() {
    return controlFile == null ? null : new String(controlFile, StandardCharsets.ISO_8859_1);
  }

  /** データファイルの予告の行（{@code 0x03 長さ dfA… LF}）。LF は含まない。 */
  String dataHeader() {
    return dataHeader;
  }

  /** データファイルの中身（最後の 0 は含まない）。 */
  byte[] data() {
    return data;
  }

  private void serve() {
    try {
      Socket accepted = server.accept();
      socket = accepted;
      connections.incrementAndGet();
      receiveJob(accepted);
    } catch (IOException closed) {
      // close() で止めたとき、またはクライアントが先に閉じたとき。
    } finally {
      finished.countDown();
    }
  }

  private void receiveJob(Socket accepted) throws IOException {
    DataInputStream in = new DataInputStream(accepted.getInputStream());
    OutputStream out = accepted.getOutputStream();
    queueLine = readLine(in);
    if (!acknowledge(STEP_QUEUE, out, accepted)) {
      return;
    }
    controlHeader = readLine(in);
    if (!acknowledge(STEP_CONTROL_HEADER, out, accepted)) {
      return;
    }
    controlFile = readFile(in, lengthOf(controlHeader));
    if (!acknowledge(STEP_CONTROL_FILE, out, accepted)) {
      return;
    }
    dataHeader = readLine(in);
    if (!acknowledge(STEP_DATA_HEADER, out, accepted)) {
      return;
    }
    data = readFile(in, lengthOf(dataHeader));
    acknowledge(STEP_DATA_FILE, out, accepted);
  }

  /** @return 続けてよいか */
  private boolean acknowledge(int step, OutputStream out, Socket accepted) throws IOException {
    if (step == faultStep && fault == Fault.ACK_THEN_RESET) {
      out.write(0);
      out.flush();
      accepted.setSoLinger(true, 0);
      accepted.close();
      return false;
    }
    if (step != faultStep || fault == Fault.NONE) {
      out.write(0);
      out.flush();
      return true;
    }
    switch (fault) {
      case NAK -> {
        out.write(NAK_VALUE);
        out.flush();
      }
      case SILENT -> {
        // クライアントが諦めて閉じるまで、読まずに待つ。
        try {
          accepted.getInputStream().read();
        } catch (IOException closed) {
          // 閉じられた。
        }
      }
      default -> accepted.close();
    }
    return false;
  }

  private static String readLine(DataInputStream in) throws IOException {
    ByteArrayOutputStream line = new ByteArrayOutputStream();
    int next;
    while ((next = in.read()) >= 0 && next != '\n') {
      line.write(next);
    }
    if (next < 0) {
      throw new IOException("行の途中で接続が閉じました");
    }
    return line.toString(StandardCharsets.ISO_8859_1);
  }

  /** 予告の行（コマンドの1文字 + 長さ + 空白 + 名前）から、長さを取り出す。 */
  private static int lengthOf(String header) {
    return Integer.parseInt(header.substring(1, header.indexOf(' ')));
  }

  /** 指定の長さのファイルと、その後ろの 0 を読む。 */
  private static byte[] readFile(DataInputStream in, int length) throws IOException {
    byte[] content = new byte[length];
    in.readFully(content);
    if (in.read() != 0) {
      throw new IOException("ファイルの後ろに 0 がありません");
    }
    return content;
  }

  @Override
  public void close() throws IOException {
    server.close();
    Socket current = socket;
    if (current != null) {
      current.close();
    }
    try {
      thread.join(2000);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }
}
