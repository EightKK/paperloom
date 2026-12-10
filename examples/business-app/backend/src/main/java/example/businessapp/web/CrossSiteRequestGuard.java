package example.businessapp.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * ほかのサイトのページから送られた、状態を変える要求（POST・PUT・PATCH・DELETE）を断る（ApiErrors が 403 にする）。
 *
 * <p>プリンタへ送る API は、指定をすべて URL の問い合わせ（?printer=…&amp;copies=…）で受け取る POST なので、社員が
 * 開いたほかのサイトのページに置いた {@code <form method=post action="http://このサーバ/api/samples/print?…">} から
 * でも送れてしまう。サーバが社内か localhost でしか見えなくても、要求を送るのは社員のブラウザなので届く。
 *
 * <p>ブラウザは、要求がどこのページから出たかを Sec-Fetch-Site で知らせる。その値が cross-site のときだけ断る。
 * ヘッダのない要求（現場の端末・curl など、ブラウザでないもの）と、same-origin・same-site・none（アドレス欄から
 * 開いたなど）は通す。これはブラウザからの他サイトの要求を止めるだけの、作例のための最小限の守り。実際の業務では、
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
    if (STATE_CHANGING_METHODS.contains(request.getMethod())
        && "cross-site".equalsIgnoreCase(request.getHeader("Sec-Fetch-Site"))) {
      throw new CrossSiteRequestException(request.getMethod(), request.getRequestURI());
    }
    return true;
  }
}
