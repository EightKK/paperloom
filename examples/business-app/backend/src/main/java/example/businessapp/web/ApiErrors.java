package example.businessapp.web;

import dev.paperloom.pdf.validation.ValidationException;
import example.businessapp.forms.PdfRenderer.PdfUnavailableException;
import java.util.NoSuchElementException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** API の誤りを、画面に出せる文（detail）を持つ RFC 9457 の形で返す。 */
@RestControllerAdvice
public class ApiErrors {

  @ExceptionHandler(NoSuchElementException.class)
  ProblemDetail notFound(NoSuchElementException error) {
    return problem(HttpStatus.NOT_FOUND, "見つかりません", error.getMessage());
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ProblemDetail badRequest(IllegalArgumentException error) {
    return problem(HttpStatus.BAD_REQUEST, "指定に誤りがあります", error.getMessage());
  }

  /** 帳票定義か印字データが、帳票定義の形式の規則に合わない。 */
  @ExceptionHandler(ValidationException.class)
  ProblemDetail invalid(ValidationException error) {
    ProblemDetail problem = problem(HttpStatus.UNPROCESSABLE_CONTENT, "帳票定義か印字データに誤りがあります", error.getMessage());
    problem.setProperty("issues", error.issues());
    return problem;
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
