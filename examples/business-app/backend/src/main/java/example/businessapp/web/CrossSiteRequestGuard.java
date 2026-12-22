package example.businessapp.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * ほかのサイトのページから送られた、状態を変える要求（POST・PUT・PATCH・DELETE）を断る（ApiErrors が 403 にする）。
 *
 * <p>プリンタへ送る API は、指定をすべて URL の問い合わせ（?printer=…&amp;copies=…）で受け取る POST なので、社員が
 * 開いたほかのサイトのページに置いた {@code <form method=post action="http://このサーバ/api/samples/print?…">} から
 * でも送れてしまう。サーバが社内か localhost でしか見えなくても、要求を送るのは社員のブラウザなので届く。
 *
 * <p>要求がどこのページから出たかは、ブラウザが付ける次のヘッダで見分ける。
 *
 * <ol>
 *   <li>Sec-Fetch-Site があれば、cross-site のときだけ断る。same-origin・same-site・none（アドレス欄から開いたなど）は通す。
 *   <li>なければ Origin を見て、要求の宛先（スキーム・ホスト・ポート）と違うか null なら断る。ブラウザは、https と
 *       localhost のほかの宛先（社内のサーバを {@code http://192.168.1.10:8080} で開いているときなど）には
 *       Sec-Fetch-Site を付けず、POST には Origin を付けるため。
 *   <li>どちらもない要求（現場の端末・curl など、ブラウザでないもの）は通す。
 * </ol>
 *
 * <p>Origin と比べる宛先は、届いた要求の Host で決まる。前に中継のサーバを置くときは、Host を書き換えずに渡す
 * （開発用のサーバ（Vite）の中継は、もとの Host のまま渡す）。
 *
 * <p>これはブラウザからの他サイトの要求を止めるだけの、作例のための最小限の守り。実際の業務では、
 * 認証と CSRF への備え（Spring Security など）を入れる（README の「実際の業務に移すとき」）。
 */
public class CrossSiteRequestGuard implements HandlerInterceptor {

  private static final Set<String> STATE_CHANGING_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

  /** ほかのサイトのページから送られた、状態を変える要求。 */
  public static class CrossSiteRequestException extends RuntimeException {

    CrossSiteRequestException(String method, String path) {
      super("ほかのサイトのページから送られた要求です：" + method + " " + path);
    }
  }

  @Override
  public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
    if (STATE_CHANGING_METHODS.contains(request.getMethod()) && isCrossSite(request)) {
      throw new CrossSiteRequestException(request.getMethod(), request.getRequestURI());
    }
    return true;
  }

  private static boolean isCrossSite(HttpServletRequest request) {
    String site = request.getHeader("Sec-Fetch-Site");
    // isCorsRequest は、Origin があって要求の宛先と違う（null を含む）ときに true になる。
    return site != null ? "cross-site".equalsIgnoreCase(site) : CorsUtils.isCorsRequest(request);
  }
}
