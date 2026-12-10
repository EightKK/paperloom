package example.businessapp.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.paperloom.pdf.RenderException;
import dev.paperloom.pdf.RenderIssue;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintException.Reason;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.ProblemDetail;

/** プリンタへ送るときの誤りを、画面へ返す形に直すところ。プリンタやサーバを立てずに、理由の分類ごとに確かめる。 */
class ApiErrorsTest {

  private static final String LIBRARY_MESSAGE = "socket://192.0.2.30:9100 に接続できません";

  private final ApiErrors errors = new ApiErrors();

  @ParameterizedTest
  @EnumSource(Reason.class)
  void 送れなかった理由は_分類と送り始めた後かを付けて返し_ライブラリの文は出さない(Reason reason) {
    ProblemDetail problem = errors.printFailed(new PrintException(reason, true, LIBRARY_MESSAGE, null));

    int expected = switch (reason) {
      case BUSY -> 503;
      case UNSUPPORTED_OPTION -> 400;
      default -> 502;
    };
    assertThat(problem.getStatus()).isEqualTo(expected);
    assertThat(problem.getTitle()).isEqualTo("プリンタへ送れませんでした");
    assertThat(problem.getProperties()).containsEntry("reason", reason.name()).containsEntry("documentSent", true);
    // 理由ごとの決まった文だけを返す。ライブラリの文（プリンタの URI を含む）が混ざらないこと。
    assertThat(problem.getDetail()).isNotBlank().doesNotContain("192.0.2.30", "socket");
  }

  @Test
  void 伝えられない指定の文は_送り方で伝えられない場合とプリンタが受け付けない場合の両方に当てはまる() {
    // UNSUPPORTED_OPTION は、Raw に2部を求めたとき（送り方）のほか、IPP のプリンタが値を断ったとき
    // （client-error-attributes-or-values-not-supported など）にもなる。
    ProblemDetail problem = errors.printFailed(new PrintException(Reason.UNSUPPORTED_OPTION, LIBRARY_MESSAGE));

    assertThat(problem.getDetail()).contains("送り方では伝えられない", "プリンタが受け付けない");
  }

  @Test
  void 送り始める前の失敗は_documentSent_を_false_で返す() {
    ProblemDetail problem = errors.printFailed(new PrintException(Reason.UNREACHABLE, LIBRARY_MESSAGE));

    assertThat(problem.getProperties()).containsEntry("documentSent", false);
  }

  @Test
  void 描けない部品があるときは_422_で問題の一覧を返す() {
    RenderIssue issue = new RenderIssue(Issue.error("BARCODE_INVALID_VALUE", "/pages/0/barcode", "値をバーコードにできません"), 0, 0, 1);

    ProblemDetail problem = errors.unrenderable(new RenderException(List.of(issue)));

    assertThat(problem.getStatus()).isEqualTo(422);
    assertThat(problem.getProperties()).containsEntry("issues", List.of(issue));
    assertThat(problem.getDetail()).contains("値をバーコードにできません");
  }
}
