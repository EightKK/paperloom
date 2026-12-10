package dev.paperloom.print;

import java.nio.charset.StandardCharsets;

/**
 * LPR（RFC 1179）の制御ファイル。ジョブの名前・利用者・部数など、データファイルの扱いを1行1命令で書いたもの。
 *
 * <p>名前は業務のデータから作ることが多く、LPR には文字コードの決まりがない。そこで、ASCII の印字できる文字だけを
 * 残し、ほかは {@code ?} にする。改行はこの置き換えで必ずなくなるので、名前で別の命令の行を足すことはできない。
 */
final class LprControlFile {

  /** 利用者の名前の長さの上限（RFC 1179 は 31 文字まで）。 */
  private static final int MAX_USER_BYTES = 31;

  /** ジョブの名前（J の行）の長さの上限（RFC 1179 は 99 文字まで）。 */
  private static final int MAX_JOB_BYTES = 99;

  /** ジョブの名前（N の行。ファイル名の位置）の長さの上限（RFC 1179 は 131 文字まで）。 */
  private static final int MAX_FILE_NAME_BYTES = 131;

  private static final char FIRST_PRINTABLE = 0x20;
  private static final char LAST_PRINTABLE = 0x7e;

  private LprControlFile() {}

  /**
   * 制御ファイルを作る。
   *
   * @param host 送り元のホスト名（H の行）
   * @param userName 利用者の名前
   * @param jobName ジョブの名前
   * @param copies 部数
   * @param dataFileName データファイルの名前（{@code dfA123paperloom-x1y2z3}）
   */
  static byte[] build(String host, String userName, String jobName, int copies, String dataFileName) {
    StringBuilder lines = new StringBuilder();
    appendLine(lines, 'H', host);
    appendLine(lines, 'P', ascii(userName, MAX_USER_BYTES, true));
    appendLine(lines, 'J', ascii(jobName, MAX_JOB_BYTES, false));
    // l は「加工せずにそのまま印刷する」。文書はプリンタに解釈させるバイト列なので、これを使う。
    // LPR では、同じファイルの l を部数だけ並べると、その部数が出る。
    for (int copy = 0; copy < copies; copy++) {
      appendLine(lines, 'l', dataFileName);
    }
    appendLine(lines, 'U', dataFileName);
    appendLine(lines, 'N', ascii(jobName, MAX_FILE_NAME_BYTES, false));
    return lines.toString().getBytes(StandardCharsets.US_ASCII);
  }

  private static void appendLine(StringBuilder lines, char command, String value) {
    lines.append(command).append(value).append('\n');
  }

  /**
   * ASCII の印字できる文字（空白から ~）だけにして、長さを切る。
   *
   * @param replaceSpace 空白も {@code _} にするか（利用者の名前は、空白で区切られると困るプリンタがあるため）
   */
  static String ascii(String text, int maxLength, boolean replaceSpace) {
    StringBuilder result = new StringBuilder();
    text.codePoints().limit(maxLength).forEach(codePoint -> result.append(replacement(codePoint, replaceSpace)));
    // サロゲートペアも1文字（?）にしているので、文字数がそのままバイト数になる。
    return result.toString();
  }

  private static char replacement(int codePoint, boolean replaceSpace) {
    if (codePoint == FIRST_PRINTABLE && replaceSpace) {
      return '_';
    }
    boolean printable = codePoint >= FIRST_PRINTABLE && codePoint <= LAST_PRINTABLE;
    return printable ? (char) codePoint : '?';
  }
}
