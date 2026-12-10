package dev.paperloom.print.ipp;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import dev.paperloom.print.PrinterAddress;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import javax.net.ssl.SSLContext;

/**
 * テスト用の IPP のプリンタ。ループバックの空いたポートで HTTP を受け、受け取った要求を記録して、決めた応答を返す。
 * 要求は本体の IppDecoder で読む（符号化そのものは IppEncoderTest でバイト単位に確かめている）。
 */
final class FakeIppPrinter implements AutoCloseable {

  /**
   * 受け取った要求。
   *
   * @param method HTTP のメソッド
   * @param path HTTP のパス
   * @param protocol HTTP の版（{@code HTTP/1.1}）
   * @param headers HTTP のヘッダ
   * @param bodyLength 受け取った本文のバイト数
   * @param request IPP の要求（文書を除く）
   * @param document 属性の後ろに続いたバイト列
   */
  record Received(
      String method, String path, String protocol, Headers headers, int bodyLength, IppMessage request, byte[] document) {}

  /** 返す応答。 */
  record Reply(int httpStatus, byte[] body, Map<String, String> headers, boolean isHanging, boolean stallsBody) {

    /** IPP の応答。 */
    static Reply ipp(IppMessage response) {
      return new Reply(200, IppEncoder.encode(response), Map.of("Content-Type", "application/ipp"), false, false);
    }

    /** 本文のない HTTP の応答。 */
    static Reply http(int status) {
      return new Reply(status, new byte[0], Map.of(), false, false);
    }

    /** 任意の本文の HTTP の応答。 */
    static Reply raw(int status, byte[] body, Map<String, String> headers) {
      return new Reply(status, body, headers, false, false);
    }

    /** 応答しない（テストの終わりまで待たせる）。 */
    static Reply hang() {
      return new Reply(0, new byte[0], Map.of(), true, false);
    }

    /**
     * 本文の長さを付けた応答のヘッダだけを送り、本文を送らずに止まる（テストの終わりまで）。HTTP クライアントの
     * 待ち時間はヘッダまでしか見ないので、全体の期限を確かめるのに使う。
     */
    static Reply stallAfterHeaders() {
      return new Reply(200, new byte[100], Map.of("Content-Type", "application/ipp"), false, true);
    }
  }

  private final HttpServer server;
  private final ExecutorService executor = Executors.newCachedThreadPool();
  private final List<Received> received = new CopyOnWriteArrayList<>();
  private final CountDownLatch release = new CountDownLatch(1);
  private volatile Function<IppMessage, Reply> responder = request -> Reply.ipp(success(request));

  private FakeIppPrinter(HttpServer server) {
    this.server = server;
    server.createContext("/", this::handle);
    server.setExecutor(executor);
    server.start();
  }

  static FakeIppPrinter start() throws IOException {
    return new FakeIppPrinter(HttpServer.create(loopback(), 0));
  }

  /**
   * HTTPS で受けるプリンタ（ipps）。
   *
   * @param tls プリンタの証明書と鍵を持つ SSLContext
   */
  static FakeIppPrinter startHttps(SSLContext tls) throws IOException {
    HttpsServer server = HttpsServer.create(loopback(), 0);
    server.setHttpsConfigurator(new HttpsConfigurator(tls));
    return new FakeIppPrinter(server);
  }

  private static InetSocketAddress loopback() {
    return new InetSocketAddress(InetAddress.getLoopbackAddress(), 0);
  }

  /** このプリンタの送り先（パスは /ipp/print。HTTPS で受けるなら ipps）。 */
  PrinterAddress address() {
    String scheme = server instanceof HttpsServer ? "ipps" : "ipp";
    return PrinterAddress.parse(scheme + "://127.0.0.1:" + server.getAddress().getPort() + "/ipp/print");
  }

  /** 要求ごとの応答を決める。 */
  void respond(Function<IppMessage, Reply> responder) {
    this.responder = responder;
  }

  /** 受け取った要求を、受け取った順に。 */
  List<Received> received() {
    return new ArrayList<>(received);
  }

  /** 最後に受け取った要求。 */
  Received last() {
    return received.getLast();
  }

  /** 成功の応答（操作の属性だけ）。 */
  static IppMessage success(IppMessage request, IppGroup... groups) {
    return response(request, IppStatus.SUCCESSFUL_OK, groups);
  }

  /** 状態の番号を決めた応答。操作の属性のグループ（文字コードと言語）を先頭に付ける。 */
  static IppMessage response(IppMessage request, int status, IppGroup... groups) {
    List<IppGroup> all = new ArrayList<>();
    all.add(new IppGroup(IppTag.OPERATION_ATTRIBUTES, List.of(
        IppAttribute.of("attributes-charset", IppValue.charset("utf-8")),
        IppAttribute.of("attributes-natural-language", IppValue.naturalLanguage("en")))));
    all.addAll(List.of(groups));
    return new IppMessage(request.version(), status, request.requestId(), all);
  }

  private void handle(HttpExchange exchange) throws IOException {
    try (exchange) {
      byte[] body = exchange.getRequestBody().readAllBytes();
      IppDecoder.Decoded decoded = IppDecoder.decodePrefix(body);
      received.add(new Received(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
          exchange.getProtocol(), exchange.getRequestHeaders(), body.length, decoded.message(),
          Arrays.copyOfRange(body, decoded.length(), body.length)));
      reply(exchange, responder.apply(decoded.message()));
    }
  }

  private void reply(HttpExchange exchange, Reply reply) throws IOException {
    if (reply.isHanging()) {
      awaitRelease();
      return;
    }
    reply.headers().forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
    exchange.sendResponseHeaders(reply.httpStatus(), reply.body().length == 0 ? -1 : reply.body().length);
    if (reply.stallsBody()) {
      exchange.getResponseBody().flush();
      awaitRelease();
      return;
    }
    try (OutputStream out = exchange.getResponseBody()) {
      out.write(reply.body());
    } catch (IOException ignored) {
      // 大きすぎる応答では、クライアントが途中で読むのをやめて接続を閉じる。
    }
  }

  private void awaitRelease() {
    try {
      release.await();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  @Override
  public void close() {
    release.countDown();
    server.stop(0);
    executor.shutdownNow();
  }
}
