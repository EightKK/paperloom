package dev.paperloom.pdf.validation;

/**
 * 検証で見つけた問題。コード（code）は帳票定義の形式で決まった名前を使う。
 *
 * @param severity error（描けない・描くと誤る）か warning（描けるが確かめたほうがよい）
 * @param code 問題の種類（schema.invalid・layout.out_of_bounds など）
 * @param path 問題のある場所（JSON Pointer。例：/body/children/2/fontPt）
 * @param message 人が読む説明
 * @param componentId 問題のある部品の id。部品が特定できないとき、その部品に id がないときは null
 * @param source 共通部品の中の問題のときの、直すファイルとその中の場所。ほかの問題では null
 */
public record Issue(
    Severity severity, String code, String path, String message, String componentId, IssueSource source) {

  /** 共通部品の中ではない問題。 */
  public Issue(Severity severity, String code, String path, String message, String componentId) {
    this(severity, code, path, message, componentId, null);
  }

  /** 部品の id のない問題。 */
  public Issue(Severity severity, String code, String path, String message) {
    this(severity, code, path, message, null, null);
  }

  /** 問題の重さ。 */
  public enum Severity {
    ERROR,
    WARNING
  }

  /** エラーの問題。派生定義の読み込み（definition パッケージ）でも使うので公開する。 */
  public static Issue error(String code, String path, String message) {
    return new Issue(Severity.ERROR, code, path, message);
  }

  /** 警告の問題。 */
  public static Issue warning(String code, String path, String message) {
    return new Issue(Severity.WARNING, code, path, message);
  }

  /** 部品の id を添えた問題。 */
  public Issue withComponentId(String id) {
    return new Issue(severity, code, path, message, id, source);
  }

  /** 直すファイルを添えた問題。 */
  public Issue withSource(IssueSource place) {
    return new Issue(severity, code, path, message, componentId, place);
  }

  public boolean isError() {
    return severity == Severity.ERROR;
  }

  @Override
  public String toString() {
    String place = (path.isEmpty() ? "/" : path) + (componentId == null ? "" : "（" + componentId + "）")
        + (source == null ? "" : "［共通部品 " + source.file() + " の " + source.path() + "］");
    return (isError() ? "エラー " : "警告 ") + code + " " + place + " " + message;
  }
}
