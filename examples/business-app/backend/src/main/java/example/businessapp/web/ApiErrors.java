package example.businessapp.web;

import dev.paperloom.pdf.RenderException;
import dev.paperloom.pdf.validation.ValidationException;
import dev.paperloom.print.PrintException;
import example.businessapp.forms.PdfRenderer.PdfUnavailableException;
import example.businessapp.web.CrossSiteRequestGuard.CrossSiteRequestException;
import java.util.NoSuchElementException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** API の誤りを、画面に出せる文（detail）を持つ RFC 9457 の形で返す。 */
@RestControllerAdvice
public class ApiErrors extends ResponseEntityExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(ApiErrors.class);

  @ExceptionHandler(NoSuchElementException.class)
  ProblemDetail notFound(NoSuchElementException error) {
    return problem(HttpStatus.NOT_FOUND, "見つかりません", error.getMessage());
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ProblemDetail badRequest(IllegalArgumentException error) {
    return problem(HttpStatus.BAD_REQUEST, "指定に誤りがあります", error.getMessage());
  }

  /**
   * 必要な指定（printer など）がない。Spring の既定のままでは本文のない 400 になり、画面はどの指定が足りないかを
   * 出せないため、ほかの誤りと同じ形で、指定の名前を入れて返す。
   */
  @Override
  protected ResponseEntity<Object> handleMissingServletRequestParameter(
      MissingServletRequestParameterException error, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    return ResponseEntity.badRequest().headers(headers).body(
        problem(HttpStatus.BAD_REQUEST, "指定に誤りがあります", "指定 " + error.getParameterName() + " がありません。"));
  }

  /**
   * API の処理に届く前に Spring が断った誤り（本文を読めない・知らない URL・使えないメソッドなど）。Spring の用意する
   * 文は英語なので、画面に出せる日本語の文に替える。
   */
  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception error, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, frameworkDetail(error));
    problem.setTitle("要求を受け付けられません");
    return super.handleExceptionInternal(error, problem, headers, status, request);
  }

  private static String frameworkDetail(Exception error) {
    return switch (error) {
      case HttpMessageNotReadableException unreadable -> "要求の本文を読めません。JSON の書き方と項目の型を確かめてください。";
      case HttpMediaTypeNotSupportedException type -> "要求の本文の形式（Content-Type）" + type.getContentType() + " は受け付けません。";
      case HttpRequestMethodNotSupportedException method -> "この URL では " + method.getMethod() + " を使えません。";
      case NoResourceFoundException missing -> "/" + missing.getResourcePath() + " はありません。";
      default -> "要求の形が誤っています。";
    };
  }

  /** 指定の形が誤っている（copies=abc など）。どの指定の、どの値かを入れて返す（理由は、必要な指定がないときと同じ）。 */
  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ProblemDetail mistypedParameter(MethodArgumentTypeMismatchException error) {
    return problem(HttpStatus.BAD_REQUEST, "指定に誤りがあります",
        "指定 " + error.getName() + " の値「" + error.getValue() + "」の形が誤っています。");
  }

  /** 帳票定義か印字データが、帳票定義の形式の規則に合わない。 */
  @ExceptionHandler(ValidationException.class)
  ProblemDetail invalid(ValidationException error) {
    ProblemDetail problem = problem(HttpStatus.UNPROCESSABLE_CONTENT, "帳票定義か印字データに誤りがあります", error.getMessage());
    problem.setProperty("issues", error.issues());
    return problem;
  }

  /**
   * 描けない部品（バーコードにできない値・読めない画像など）があるので、PDF を作らなかった（strict。プリンタへ
   * 送るとき）。どの部品かは issues に入れる。
   */
  @ExceptionHandler(RenderException.class)
  ProblemDetail unrenderable(RenderException error) {
    ProblemDetail problem = problem(HttpStatus.UNPROCESSABLE_CONTENT, "描けない部品があるので印刷しません", error.getMessage());
    problem.setProperty("issues", error.issues());
    return problem;
  }

  /**
   * プリンタへ送れなかった。プリンタの都合なので、サーバの先（上流）の誤りとして 502 にする。混んでいて時間を
   * おけば送れる見込みがある BUSY だけは 503 にする。UNSUPPORTED_OPTION（その送り方では伝えられない指定。Raw に2部
   * など。または IPP のプリンタが、指定の値や組み合わせを受け付けないと答えた）は、要求の側を変えれば済むので 400 にする。
   *
   * <p>reason（理由の分類）と documentSent（文書を送り始めた後か）も返す。documentSent が true なら印刷された
   * かもしれないので、画面はプリンタを確かめてから送り直すよう知らせる（そのまま送り直すと二重に出るため）。
   *
   * <p>画面に出す文（detail）には、ライブラリの文をそのまま使わない。ライブラリの文にはプリンタの URI が入り、
   * 一覧で URI を隠していても、社内の機器のアドレスが画面を開ける人すべてに見えてしまうため。ライブラリの文は
   * サーバのログに残し、原因を調べる人だけが読めるようにする。
   */
  @ExceptionHandler(PrintException.class)
  ProblemDetail printFailed(PrintException error) {
    LOG.warn("プリンタへ送れませんでした（{}、documentSent={}）：{}", error.reason(), error.documentSent(),
        error.getMessage(), error);
    ProblemDetail problem = problem(printStatus(error.reason()), "プリンタへ送れませんでした", printDetail(error.reason()));
    problem.setProperty("reason", error.reason().name());
    problem.setProperty("documentSent", error.documentSent());
    return problem;
  }

  private static HttpStatus printStatus(PrintException.Reason reason) {
    return switch (reason) {
      case BUSY -> HttpStatus.SERVICE_UNAVAILABLE;
      case UNSUPPORTED_OPTION -> HttpStatus.BAD_REQUEST;
      default -> HttpStatus.BAD_GATEWAY;
    };
  }

  /** 理由の分類ごとの、画面に出す文。プリンタのアドレスや応答の中身は入れない。 */
  private static String printDetail(PrintException.Reason reason) {
    return switch (reason) {
      case UNREACHABLE -> "プリンタに接続できません。電源とネットワークを確かめてください。";
      case TIMEOUT -> "プリンタから応答がありません。";
      case CONNECTION_LOST -> "プリンタとの接続が途中で切れました。";
      case BUSY -> "プリンタが混んでいます。時間をおいて送り直してください。";
      case REJECTED -> "プリンタが印刷を受け付けませんでした。プリンタの状態を確かめてください。";
      case UNSUPPORTED_FORMAT -> "このプリンタは、PDF をそのまま印刷できません。";
      case UNSUPPORTED_OPTION ->
          "求められた指定（部数など）は、このプリンタへの送り方では伝えられないか、プリンタが受け付けない指定です。指定を変えてください。";
      case INVALID_RESPONSE -> "プリンタの応答を読めませんでした。";
    };
  }

  /** ほかのサイトのページから送られた、状態を変える要求（CrossSiteRequestGuard）。 */
  @ExceptionHandler(CrossSiteRequestException.class)
  ProblemDetail crossSite(CrossSiteRequestException error) {
    LOG.warn("{}", error.getMessage());
    return problem(HttpStatus.FORBIDDEN, "ほかのサイトからの要求は受け付けません",
        "ほかのサイトのページから送られた要求なので、受け付けませんでした。この業務アプリの画面から操作してください。");
  }

  @ExceptionHandler(PdfUnavailableException.class)
  ProblemDetail unavailable(PdfUnavailableException error) {
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "サーバで PDF を作れません", error.getMessage());
  }

  @ExceptionHandler(IllegalStateException.class)
  ProblemDetail conflict(IllegalStateException error) {
    return problem(HttpStatus.CONFLICT, "処理できません", error.getMessage());
  }

  private static ProblemDetail problem(HttpStatus status, String title, String detail) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    return problem;
  }
}
