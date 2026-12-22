package dev.paperloom.print.ipp;

import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintException.Reason;
import dev.paperloom.print.PrintSettings;
import dev.paperloom.print.PrinterAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * IPP の要求を HTTP の POST で送り、応答の本文を受け取る（RFC 8010 4）。
 *
 * <ul>
 *   <li>プリンタは社内の LAN にあるので、JVM の既定のプロキシは使わない（プロキシを通すと届かないか、社外へ出る）。
 *   <li>転送（3xx）には従わない。プリンタの応答で、文書を別の送り先へ送らされないようにする。
 *   <li>HTTP クライアントは送るたびに作って閉じる。プリンタを気軽に作っても、通信のスレッドが残らないようにする。
 *   <li>文書は写しを作らずに要求の後ろへつなぐ。長さが分かるので、分割せず Content-Length を付けて送る
 *       （分割した送信を受け付けない機種があるため）。
 * </ul>
 */
public final class IppTransport {

  /**
   * 応答の本文の上限。プリンタの属性の応答は大きくても数百 KB で、これを超えるのは IPP のプリンタではない相手か
   * 壊れた相手。読み続けてメモリーを使い切らないようにする。
   */
  static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;

  private static final String CONTENT_TYPE = "application/ipp";
  private static final int HTTP_OK = 200;
  private static final int HTTP_UNAUTHORIZED = 401;
  private static final int HTTP_FORBIDDEN = 403;
  private static final int HTTP_NOT_FOUND = 404;
  private static final int HTTP_UPGRADE_REQUIRED = 426;
  private static final int HTTP_SERVICE_UNAVAILABLE = 503;
  private static final int HTTP_REDIRECT_CLASS = 3;

  private final PrinterAddress address;
  private final PrintSettings settings;
  private final URI endpoint;

  /** 送り先と接続の設定。ここでは通信しない。 */
  public IppTransport(PrinterAddress address, PrintSettings settings) {
    this.address = address;
    this.settings = settings;
    String scheme = address.secure() ? "https" : "http";
    this.endpoint = URI.create(scheme + "://" + address.host() + ":" + address.port() + address.path());
  }

  /**
   * 要求（と文書）を送り、HTTP 200 の応答の本文を返す。
   *
   * @param request 符号化した IPP の要求
   * @param document 要求の後ろに続ける文書。文書のない操作では null
   * @throws PrintException 接続できない、時間切れ、通信が切れた、HTTP 200 以外の応答、応答が大きすぎる
   */
  public byte[] post(byte[] request, byte[] document) {
    if (Thread.currentThread().isInterrupted()) {
      // 中断されたスレッドで送り始めると、待つところですぐ中断されるので、送ったかどうか分からない失敗になる。
      // 何も送らないうちに断り、文書は送っていないと伝える。中断の印は、呼び出し側のために残す。
      throw TransportFailures.interrupted(address.uri());
    }
    // HttpRequest の timeout は接続の時間も数えるので使わない（応答の待ち時間が短いと、接続を途中であきらめる）。
    CountDownLatch started = new CountDownLatch(1);
    HttpRequest httpRequest = HttpRequest.newBuilder(endpoint)
        .header("Content-Type", CONTENT_TYPE)
        .POST(notifyingStart(body(request, document), started))
        .build();
    try (HttpClient client = newClient()) {
      return exchange(client, httpRequest, started, document != null);
    }
  }

  private static BodyPublisher body(byte[] request, byte[] document) {
    if (document == null) {
      return BodyPublishers.ofByteArray(request);
    }
    return BodyPublishers.concat(BodyPublishers.ofByteArray(request), BodyPublishers.ofByteArray(document));
  }

  /** 本文を送り始めるとき（接続と TLS の取り決めを終えた後）に started を知らせる。応答の待ち時間をここから数える。 */
  private static BodyPublisher notifyingStart(BodyPublisher body, CountDownLatch started) {
    return BodyPublishers.fromPublisher(subscriber -> {
      started.countDown();
      body.subscribe(subscriber);
    }, body.contentLength());
  }

  private HttpClient newClient() {
    HttpClient.Builder builder = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(settings.connectTimeout())
        .followRedirects(HttpClient.Redirect.NEVER)
        .proxy(HttpClient.Builder.NO_PROXY);
    settings.sslContext().ifPresent(builder::sslContext);
    return builder.build();
  }

  /**
   * 応答を待つ。送り始めてから、本文を含む応答の全体が届くまでを、応答の待ち時間で打ち切る。送り始めないまま
   * 止まる相手（TLS の取り決めに答えないなど）でも終わるよう、全体は接続と応答の時間を足した時間までにする。
   * やめたときは通信を打ち切ってからクライアントを閉じる（閉じるときに、終わらない通信を待ち続けないため）。
   */
  private byte[] exchange(HttpClient client, HttpRequest request, CountDownLatch started, boolean hasDocument) {
    String uri = address.uri();
    CompletableFuture<HttpResponse<byte[]>> pending =
        client.sendAsync(request, info -> new BoundedBodySubscriber(MAX_RESPONSE_BYTES));
    // 接続できなかったときも、送り始めるのを待ち続けない。
    pending.whenComplete((response, error) -> started.countDown());
    long responseNanos = settings.responseTimeout().toNanos();
    long totalNanos = settings.connectTimeout().toNanos() + responseNanos;
    long start = System.nanoTime();
    try {
      // 時間内に送り始めなければ残りの時間がなくなり、次の get が時間切れにする。
      started.await(totalNanos, TimeUnit.NANOSECONDS);
      long remainingNanos = totalNanos - (System.nanoTime() - start);
      HttpResponse<byte[]> response = pending.get(Math.min(responseNanos, remainingNanos), TimeUnit.NANOSECONDS);
      return checkStatus(response, hasDocument);
    } catch (ExecutionException error) {
      throw TransportFailures.of(error.getCause(), hasDocument, uri);
    } catch (TimeoutException error) {
      client.shutdownNow();
      throw TransportFailures.timeout(hasDocument, uri, error);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      client.shutdownNow();
      throw TransportFailures.connectionLost(hasDocument, uri, error);
    }
  }

  /**
   * HTTP の状態を見る。認証・パス・TLS の求め・混雑はプリンタが要求を処理せずに返すので、文書は印刷されない。
   * それ以外の想定しない応答は、プリンタがどう扱ったか分からないので、文書を送っていれば送った扱いにする。
   */
  private byte[] checkStatus(HttpResponse<byte[]> response, boolean hasDocument) {
    int status = response.statusCode();
    if (status == HTTP_OK) {
      return response.body();
    }
    String uri = address.uri();
    throw switch (status) {
      case HTTP_UNAUTHORIZED, HTTP_FORBIDDEN -> new PrintException(Reason.REJECTED,
          "プリンタが認証を求めています（HTTP " + status + "）。このライブラリは認証に対応していないので、"
              + "プリンタの設定で認証なしの印刷を許可してください：" + uri);
      case HTTP_NOT_FOUND -> new PrintException(Reason.REJECTED,
          "プリンタにそのパスがありません（HTTP 404）。URI のパスを確かめてください：" + uri);
      case HTTP_UPGRADE_REQUIRED -> new PrintException(Reason.REJECTED,
          "プリンタが TLS での接続を求めています（HTTP 426）。URI を ipps:// で始めてください：" + uri);
      case HTTP_SERVICE_UNAVAILABLE -> new PrintException(Reason.BUSY,
          "プリンタが一時的に受け付けていません（HTTP 503）：" + uri);
      default -> new PrintException(Reason.INVALID_RESPONSE, hasDocument, unexpectedStatus(status, uri), null);
    };
  }

  private static String unexpectedStatus(int status, String uri) {
    String redirect = status / 100 == HTTP_REDIRECT_CLASS ? "。転送には従いません" : "";
    return "プリンタが IPP の応答を返しません（HTTP " + status + redirect + "）：" + uri;
  }
}
