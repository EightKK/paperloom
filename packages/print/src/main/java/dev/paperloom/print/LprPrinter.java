package dev.paperloom.print;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * LPR（RFC 1179。ポート 515）で印刷するプリンタ。古くからある送り方で、複合機の多くが受け付ける。
 * URI は {@code lpd://ホスト/キューの名前}。
 *
 * <p>文書は、キューへ送る「データファイル」と、その扱いを書いた「制御ファイル」の2つで送る。伝えられる指定は
 * 部数だけで、それ以外の指定があれば送らずに断る（IPP を使う）。文書の形式は伝えられず、プリンタが中身を見て
 * 判断する。プリンタが応答するのは、受け取った（キューに入れた）ことまでで、印刷できたかは分からない。
 */
public final class LprPrinter implements NetworkPrinter {

  /** ホスト名に付ける乱数の文字数と、その文字の種類（36 進の1桁）。 */
  private static final int HOST_TOKEN_LENGTH = 6;

  private static final int HOST_TOKEN_RADIX = 36;

  /**
   * 送り元のホスト名（H の行と、制御ファイル・データファイルの名前の後ろ）。{@code InetAddress.getLocalHost()} は
   * 遅いことも失敗することもあり、サーバの名前をプリンタへ漏らしてしまうので使わない。
   *
   * <p>LPD はファイル名（{@code cfA} + 3桁の番号 + ホスト名）でジョブを見分けるので、固定の値にすると、同じプリンタへ
   * 送るほかのプロセス（別のアプリのインスタンスやコマンドライン）とファイル名が重なり、ジョブを上書きしたり
   * 断られたりする。そこで、プロセスごとに乱数の6文字（英小文字と数字）を付ける。RFC 1179 の上限（31 文字）に収まる。
   */
  private static final String HOST = "paperloom-" + randomToken();

  /** ジョブの番号の桁数（3桁。RFC 1179 がファイル名に 3 桁の番号を付けるため）。 */
  private static final int JOB_NUMBER_LIMIT = 1000;

  /** プロセスの中で番号が重ならないよう共有する。開始位置はばらつかせ、再起動の直後に同じ番号が続かないようにする。 */
  private static final AtomicInteger JOB_NUMBER =
      new AtomicInteger(ThreadLocalRandom.current().nextInt(JOB_NUMBER_LIMIT));

  private static final byte[] END_OF_FILE = {0};
  /** RFC 1179 の命令の番号。キューの指定（受信ジョブ）の後は、サブ命令として制御ファイルとデータファイルを送る。 */
  private static final int RECEIVE_CONTROL_FILE = 2;
  private static final int RECEIVE_DATA_FILE = 3;
  private static final int RECEIVE_JOB = 2;

  /** 順に進める場面。プリンタが断ったときのメッセージに使う。 */
  private enum Step {
    QUEUE("キューの指定", "キューの名前を確かめてください"),
    CONTROL_HEADER("制御ファイルの送信の予告", "プリンタがジョブを受け付けない設定になっていないか確かめてください"),
    CONTROL_FILE("制御ファイルの送信", "プリンタがジョブの指定を受け付けられなかった可能性があります"),
    DATA_HEADER("データファイルの送信の予告", "プリンタの空き容量や受け付けの設定を確かめてください"),
    DATA_FILE("データファイルの送信", "プリンタが文書を受け取った後に断りました。プリンタの表示を確かめてください");

    private final String label;
    private final String hint;

    Step(String label, String hint) {
      this.label = label;
      this.hint = hint;
    }
  }

  private final PrinterAddress address;
  private final PrintSettings settings;

  /**
   * 送り先を使う。ここでは通信しない。
   *
   * @param address LPR の送り先（{@link PrintProtocol#LPR}）
   * @param settings 接続の設定
   * @throws IllegalArgumentException 送り先が LPR でない
   */
  public LprPrinter(PrinterAddress address, PrintSettings settings) {
    if (Objects.requireNonNull(address, "address").protocol() != PrintProtocol.LPR) {
      throw new IllegalArgumentException("LPR の送り先ではありません：" + address);
    }
    this.address = address;
    this.settings = Objects.requireNonNull(settings, "settings");
  }

  /** 次のジョブの番号。3桁に収まるよう、999 の次は 0 に戻る。 */
  static int nextJobNumber(int current) {
    return (current + 1) % JOB_NUMBER_LIMIT;
  }

  /** 36 進の乱数を、0 で埋めて決まった桁数にする。ほかのプロセスと重なりにくいよう、SecureRandom で作る。 */
  private static String randomToken() {
    long bound = 1;
    for (int digit = 0; digit < HOST_TOKEN_LENGTH; digit++) {
      bound *= HOST_TOKEN_RADIX;
    }
    String token = Long.toString(new SecureRandom().nextLong(bound), HOST_TOKEN_RADIX);
    return "0".repeat(HOST_TOKEN_LENGTH - token.length()) + token;
  }

  @Override
  public PrinterAddress address() {
    return address;
  }

  @Override
  public PrintReceipt print(PrintDocument document, PrintOptions options) {
    rejectUnsupported(options);
    // 既定のロケールによっては ASCII でない数字になるので、ロケールを決めて書く（ファイル名は ASCII で送る）。
    String number = String.format(Locale.ROOT, "%03d", JOB_NUMBER.getAndUpdate(LprPrinter::nextJobNumber));
    String controlName = "cfA" + number + HOST;
    String dataName = "dfA" + number + HOST;
    byte[] control = LprControlFile.build(
        HOST, options.userName(), options.jobName(), options.copies().orElse(1), dataName);
    try (PrinterSocket socket = PrinterSocket.open(address, settings)) {
      exchange(socket, Step.QUEUE, false, text(RECEIVE_JOB, address.path()));
      exchange(socket, Step.CONTROL_HEADER, false, text(RECEIVE_CONTROL_FILE, control.length + " " + controlName));
      exchange(socket, Step.CONTROL_FILE, false, control, END_OF_FILE);
      exchange(socket, Step.DATA_HEADER, false, text(RECEIVE_DATA_FILE, document.data().length + " " + dataName));
      // ここから文書を書くので、失敗しても一部は届いている。
      exchange(socket, Step.DATA_FILE, true, document.data(), END_OF_FILE);
    }
    return PrintReceipt.sent(address);
  }

  @Override
  public PrinterStatus status() {
    try (PrinterSocket socket = PrinterSocket.open(address, settings)) {
      return PrinterStatus.reachable();
    }
  }

  private static void rejectUnsupported(PrintOptions options) {
    List<String> unsupported = options.specified().stream().filter(name -> !name.equals("copies")).toList();
    if (!unsupported.isEmpty()) {
      throw new PrintException(
          PrintException.Reason.UNSUPPORTED_OPTION,
          "LPR（lpd://）で伝えられる印刷の指定は部数だけです：" + String.join("・", unsupported)
              + "。指定が要るときは IPP（ipp://）で送ってください");
    }
  }

  /** 命令の行。先頭の1バイトが命令の種類（RFC 1179 の番号）で、LF で終える。 */
  private static byte[] text(int command, String arguments) {
    return ((char) command + arguments + "\n").getBytes(StandardCharsets.US_ASCII);
  }

  /** 送って、確認の1バイトを読む。0 以外は断られたということ。 */
  private void exchange(PrinterSocket socket, Step step, boolean documentSent, byte[]... parts) {
    int ack;
    try {
      for (byte[] part : parts) {
        socket.write(part);
      }
      ack = socket.readByte(settings.responseTimeout());
    } catch (IOException error) {
      throw socket.failure(error, documentSent, step.label);
    }
    if (ack < 0) {
      throw new PrintException(
          PrintException.Reason.CONNECTION_LOST,
          documentSent,
          address.uri() + " が「" + step.label + "」の確認を返さずに接続を閉じました",
          null);
    }
    if (ack != 0) {
      throw new PrintException(
          PrintException.Reason.REJECTED,
          documentSent,
          address.uri() + " が「" + step.label + "」を断りました（確認の値 " + ack + "）。" + step.hint,
          null);
    }
  }
}
