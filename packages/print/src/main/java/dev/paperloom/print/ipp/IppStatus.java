package dev.paperloom.print.ipp;

import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintException.Reason;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * IPP の応答の状態の番号（RFC 8011 5.4.15 の status-code と、PWG が足したもの）。番号から名前（keyword）と、
 * 失敗の理由（{@link Reason}）を引く。
 */
public final class IppStatus {

  /** 成功。 */
  public static final int SUCCESSFUL_OK = 0x0000;

  /** 成功したが、指定の一部を無視したか近い値に替えた（替えた属性は応答の unsupported のグループに入る）。 */
  public static final int SUCCESSFUL_OK_IGNORED_OR_SUBSTITUTED = 0x0001;

  /** 成功を表す番号の上限。0x0000〜0x00FF が成功（RFC 8011 13.1）。 */
  private static final int MAX_SUCCESSFUL = 0x00FF;

  public static final int CLIENT_ERROR_DOCUMENT_FORMAT_NOT_SUPPORTED = 0x040A;
  public static final int CLIENT_ERROR_ATTRIBUTES_OR_VALUES_NOT_SUPPORTED = 0x040B;
  public static final int CLIENT_ERROR_CONFLICTING_ATTRIBUTES = 0x040E;
  public static final int SERVER_ERROR_SERVICE_UNAVAILABLE = 0x0502;

  /** プリンタがその版の IPP に対応しない。古い版で送り直す合図。 */
  public static final int SERVER_ERROR_VERSION_NOT_SUPPORTED = 0x0503;

  /**
   * 機械の誤り（紙づまりなど）。直せば同じ要求が通るので、一時的に受け付けない（{@link Reason#BUSY}）とする。
   */
  public static final int SERVER_ERROR_DEVICE_ERROR = 0x0504;

  public static final int SERVER_ERROR_TEMPORARY_ERROR = 0x0505;
  public static final int SERVER_ERROR_NOT_ACCEPTING_JOBS = 0x0506;
  public static final int SERVER_ERROR_BUSY = 0x0507;

  /** 文書を送っている途中で、ジョブが取り消された。ジョブはできていて、一部が印刷されたかもしれない。 */
  public static final int SERVER_ERROR_JOB_CANCELED = 0x0508;

  /** ジョブが溜まりすぎていて、いまは受け取れない。溜まった分が出れば送れる。 */
  public static final int SERVER_ERROR_TOO_MANY_JOBS = 0x050B;

  private static final Map<Integer, String> KEYWORDS = Map.ofEntries(
      Map.entry(0x0000, "successful-ok"),
      Map.entry(0x0001, "successful-ok-ignored-or-substituted-attributes"),
      Map.entry(0x0002, "successful-ok-conflicting-attributes"),
      Map.entry(0x0400, "client-error-bad-request"),
      Map.entry(0x0401, "client-error-forbidden"),
      Map.entry(0x0402, "client-error-not-authenticated"),
      Map.entry(0x0403, "client-error-not-authorized"),
      Map.entry(0x0404, "client-error-not-possible"),
      Map.entry(0x0405, "client-error-timeout"),
      Map.entry(0x0406, "client-error-not-found"),
      Map.entry(0x0407, "client-error-gone"),
      Map.entry(0x0408, "client-error-request-entity-too-large"),
      Map.entry(0x0409, "client-error-request-value-too-long"),
      Map.entry(0x040A, "client-error-document-format-not-supported"),
      Map.entry(0x040B, "client-error-attributes-or-values-not-supported"),
      Map.entry(0x040C, "client-error-uri-scheme-not-supported"),
      Map.entry(0x040D, "client-error-charset-not-supported"),
      Map.entry(0x040E, "client-error-conflicting-attributes"),
      Map.entry(0x040F, "client-error-compression-not-supported"),
      Map.entry(0x0410, "client-error-compression-error"),
      Map.entry(0x0411, "client-error-document-format-error"),
      Map.entry(0x0412, "client-error-document-access-error"),
      Map.entry(0x0418, "client-error-document-password-error"),
      Map.entry(0x0419, "client-error-document-permission-error"),
      Map.entry(0x041A, "client-error-document-security-error"),
      Map.entry(0x041B, "client-error-document-unprintable-error"),
      Map.entry(0x041C, "client-error-account-info-needed"),
      Map.entry(0x041D, "client-error-account-closed"),
      Map.entry(0x041E, "client-error-account-limit-reached"),
      Map.entry(0x041F, "client-error-account-authorization-failed"),
      Map.entry(0x0500, "server-error-internal-error"),
      Map.entry(0x0501, "server-error-operation-not-supported"),
      Map.entry(0x0502, "server-error-service-unavailable"),
      Map.entry(0x0503, "server-error-version-not-supported"),
      Map.entry(0x0504, "server-error-device-error"),
      Map.entry(0x0505, "server-error-temporary-error"),
      Map.entry(0x0506, "server-error-not-accepting-jobs"),
      Map.entry(0x0507, "server-error-busy"),
      Map.entry(0x0508, "server-error-job-canceled"),
      Map.entry(0x0509, "server-error-multiple-document-jobs-not-supported"),
      Map.entry(0x050A, "server-error-printer-is-deactivated"),
      Map.entry(0x050B, "server-error-too-many-jobs"),
      Map.entry(0x050C, "server-error-too-many-documents"));

  /**
   * 番号の上位の1バイトが表す分類（RFC 8011 13.1。0x04xx は要求の誤り、0x05xx はプリンタの側の誤り）。
   * 表にない新しい番号でも、分類までは説明に書けるようにする。
   */
  private static final int CLIENT_ERROR_CLASS = 0x04;

  private static final int SERVER_ERROR_CLASS = 0x05;

  private static final int SUCCESSFUL_CLASS = 0x00;

  private IppStatus() {}

  /** 成功か（0x0000〜0x00FF）。 */
  public static boolean isSuccess(int code) {
    return code >= 0 && code <= MAX_SUCCESSFUL;
  }

  /** 番号の名前（{@code client-error-document-format-not-supported} など）。表にない番号は分類だけ。 */
  public static String keyword(int code) {
    String keyword = KEYWORDS.get(code);
    if (keyword != null) {
      return keyword;
    }
    return switch (code >>> 8) {
      case SUCCESSFUL_CLASS -> "successful";
      case CLIENT_ERROR_CLASS -> "client-error";
      case SERVER_ERROR_CLASS -> "server-error";
      default -> "unknown-status";
    };
  }

  /** 失敗の番号を、呼び出し側が次にすることで分けた理由にする。 */
  public static Reason reason(int code) {
    return switch (code) {
      case CLIENT_ERROR_DOCUMENT_FORMAT_NOT_SUPPORTED -> Reason.UNSUPPORTED_FORMAT;
      // 指定の値に対応しない・指定どうしが両立しない は、どちらも指定を変えれば通るので同じ理由にする。
      case CLIENT_ERROR_ATTRIBUTES_OR_VALUES_NOT_SUPPORTED, CLIENT_ERROR_CONFLICTING_ATTRIBUTES ->
          Reason.UNSUPPORTED_OPTION;
      case SERVER_ERROR_SERVICE_UNAVAILABLE, SERVER_ERROR_DEVICE_ERROR, SERVER_ERROR_TEMPORARY_ERROR,
          SERVER_ERROR_NOT_ACCEPTING_JOBS, SERVER_ERROR_BUSY, SERVER_ERROR_TOO_MANY_JOBS -> Reason.BUSY;
      default -> Reason.REJECTED;
    };
  }

  /**
   * 失敗の応答を例外にする。プリンタの説明と属性の名前は、{@link PrinterText} で整えてからメッセージに書く。
   *
   * <p>プリンタは要求を断ったと答えているので、ふつうは文書は印刷されない（documentSent は false）。ただし文書を
   * 送った要求（Print-Job）で、応答にジョブの番号（ジョブの属性の job-id）があるとき（ジョブはできている）と、
   * server-error-job-canceled（送っている途中で取り消された）のときは、印刷されたかもしれないので true にする。
   *
   * @param response 失敗の番号の応答
   * @param printerUri 説明に書く送り先
   * @param hasDocument 文書を付けて送った要求か
   */
  public static PrintException failure(IppMessage response, String printerUri, boolean hasDocument) {
    int code = response.code();
    StringBuilder message = new StringBuilder("プリンタが要求を受け付けませんでした：")
        .append(keyword(code))
        .append(String.format(Locale.ROOT, "（0x%04X）", code))
        .append("。送り先：")
        .append(printerUri);
    response.attribute(IppTag.OPERATION_ATTRIBUTES, "status-message")
        .flatMap(IppAttribute::firstText)
        .ifPresent(text -> message.append("。プリンタの説明：").append(PrinterText.clean(text)));
    List<String> unsupported = PrinterText.clean(response.names(IppTag.UNSUPPORTED_ATTRIBUTES));
    if (!unsupported.isEmpty()) {
      message.append("。プリンタが対応していない指定：").append(String.join(", ", unsupported));
    }
    boolean jobCreated = response.attribute(IppTag.JOB_ATTRIBUTES, "job-id").isPresent();
    boolean documentSent = hasDocument && (jobCreated || code == SERVER_ERROR_JOB_CANCELED);
    return new PrintException(reason(code), documentSent, message.toString(), null);
  }
}
