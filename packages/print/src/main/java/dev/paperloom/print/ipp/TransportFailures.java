package dev.paperloom.print.ipp;

import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintException.Reason;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLHandshakeException;

/**
 * HTTP の送受信で起きた例外を、{@link PrintException} の理由に分ける。
 *
 * <p>HTTP クライアントは例外を別の例外で包んで投げることがあるので、原因をたどって判断する。
 */
final class TransportFailures {

  /** 原因をたどる深さの上限。原因が輪になっている例外でも止まるようにする。 */
  private static final int MAX_CAUSE_DEPTH = 16;

  /** TLS で失敗したときの手がかり。プリンタの証明書は自己署名のことが多く、JVM の既定では信頼されない。 */
  private static final String TLS_HINT = "自己署名の証明書なら、それを信頼する SSLContext を PrintSettings に渡してください";

  private TransportFailures() {}

  /**
   * @param failure 送受信で起きた例外
   * @param hasDocument 文書を付けて送ったか。接続できた後の失敗では、プリンタが文書を受け取って印刷したかもしれない
   * @param uri 説明に書く送り先
   */
  static PrintException of(Throwable failure, boolean hasDocument, String uri) {
    if (has(failure, BoundedBodySubscriber.ResponseTooLargeException.class)) {
      return new PrintException(Reason.INVALID_RESPONSE, hasDocument,
          "プリンタの応答が大きすぎるので読むのをやめました（IPP のプリンタではない相手かもしれません）：" + uri, failure);
    }
    if (isUnreachable(failure)) {
      return new PrintException(Reason.UNREACHABLE, false,
          "プリンタに接続できません（電源・アドレス・ポート・経路を確かめてください）：" + uri, failure);
    }
    if (has(failure, SSLHandshakeException.class)) {
      // 証明書を信頼できないなど、TLS の取り決めが失敗した。文書は取り決めの後に送るので、まだ送っていない。
      return new PrintException(Reason.UNREACHABLE, false, "プリンタと TLS で接続できません（" + TLS_HINT + "）：" + uri, failure);
    }
    if (has(failure, HttpTimeoutException.class)) {
      return timeout(hasDocument, uri, failure);
    }
    if (has(failure, SSLException.class)) {
      // TLS の取り決めの途中か後かを例外の型では見分けられないので、文書を送ったかもしれない側に倒す。
      return new PrintException(Reason.CONNECTION_LOST, hasDocument,
          "プリンタとの TLS の通信が失敗しました（" + TLS_HINT + "。TLS に対応しないポートなら ipp:// で送ってください）：" + uri,
          failure);
    }
    return connectionLost(hasDocument, uri, failure);
  }

  /** 時間内に応答がない。 */
  static PrintException timeout(boolean hasDocument, String uri, Throwable cause) {
    return new PrintException(Reason.TIMEOUT, hasDocument, "プリンタが時間内に応答しません：" + uri, cause);
  }

  /** 通信の途中で切れた（待っている間に割り込まれた場合も含む）。 */
  static PrintException connectionLost(boolean hasDocument, String uri, Throwable cause) {
    return new PrintException(Reason.CONNECTION_LOST, hasDocument, "プリンタとの通信が途中で切れました：" + uri, cause);
  }

  /** 送り始める前に、スレッドが中断されていた。何も送っていない。 */
  static PrintException interrupted(String uri) {
    return new PrintException(Reason.CONNECTION_LOST, false, "スレッドが中断されているので、送りませんでした：" + uri, null);
  }

  /** 接続する前の失敗か。接続の時間切れは HttpTimeoutException の一種なので、応答の時間切れより先に見分ける。 */
  private static boolean isUnreachable(Throwable failure) {
    return has(failure, HttpConnectTimeoutException.class)
        || has(failure, ConnectException.class)
        || has(failure, NoRouteToHostException.class)
        || has(failure, UnknownHostException.class)
        || has(failure, UnresolvedAddressException.class);
  }

  private static boolean has(Throwable failure, Class<? extends Throwable> type) {
    Throwable current = failure;
    for (int depth = 0; current != null && depth < MAX_CAUSE_DEPTH; depth++) {
      if (type.isInstance(current)) {
        return true;
      }
      current = current.getCause();
    }
    return false;
  }
}
