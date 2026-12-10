package dev.paperloom.print;

import java.io.IOException;
import java.util.Objects;

/**
 * Raw（ポート 9100 に、文書のバイト列をそのまま送る）で印刷するプリンタ。JetDirect、AppSocket、ソケット印刷とも呼ばれる。
 *
 * <p>送ったバイト列をどう読むかは、プリンタが決める。PDF を直接印刷できる機種には PDF を、ラベルプリンタには
 * その機種の命令（ZPL・TSPL など）を、そのまま送る。形式を伝える方法はない。
 *
 * <p>Raw には応答がないので、プリンタが文書を受け入れたか、印刷したかは分からない。送り終えて接続を閉じたところで
 * 成功とする（プリンタが強制的に切ったときは成功としない）。印刷の指定（部数・両面など）も伝えられないので、
 * 指定があれば送らずに断る（IPP を使う）。
 * ジョブの名前と利用者の名前は、送る場所がないので送らない。
 */
public final class RawPrinter implements NetworkPrinter {

  private final PrinterAddress address;
  private final PrintSettings settings;

  /**
   * 送り先を使う。ここでは通信しない。
   *
   * @param address Raw の送り先（{@link PrintProtocol#RAW}）
   * @param settings 接続の設定
   * @throws IllegalArgumentException 送り先が Raw でない
   */
  public RawPrinter(PrinterAddress address, PrintSettings settings) {
    if (Objects.requireNonNull(address, "address").protocol() != PrintProtocol.RAW) {
      throw new IllegalArgumentException("Raw の送り先ではありません：" + address);
    }
    this.address = address;
    this.settings = Objects.requireNonNull(settings, "settings");
  }

  @Override
  public PrinterAddress address() {
    return address;
  }

  @Override
  public PrintReceipt print(PrintDocument document, PrintOptions options) {
    if (!options.specified().isEmpty()) {
      throw new PrintException(
          PrintException.Reason.UNSUPPORTED_OPTION,
          "Raw（socket://）では印刷の指定を伝えられません：" + String.join("・", options.specified())
              + "。指定が要るときは IPP（ipp://）で送ってください");
    }
    try (PrinterSocket socket = PrinterSocket.open(address, settings)) {
      send(socket, document.data());
      finish(socket);
    }
    return PrintReceipt.sent(address);
  }

  @Override
  public PrinterStatus status() {
    try (PrinterSocket socket = PrinterSocket.open(address, settings)) {
      return PrinterStatus.reachable();
    }
  }

  private static void send(PrinterSocket socket, byte[] data) {
    try {
      socket.write(data);
    } catch (IOException error) {
      // 書き始めているので、一部が印刷されたかもしれない。
      throw socket.failure(error, true, "文書の送信");
    }
  }

  /**
   * 送り終えたことを伝えて、プリンタが閉じるのを待つ。
   *
   * <p>受け取っていないデータが残る接続をいきなり閉じると、OS が接続を RST（強制切断）で終わらせ、プリンタが
   * 読み込み済みのデータを捨てることがある。そこで、先にこちらの送信だけを閉じ（半閉じ）、プリンタが読み終えて
   * 閉じるのを待つ。
   *
   * <p>プリンタが待ち時間のうちに閉じなければ、全部を書き終えているので成功とする（閉じない機種があるため）。
   * 強制的に切られた（RST）ときは、書き終えていても、プリンタが受け取ったデータを読まずに捨てたかもしれないので、
   * 成功とせず {@link PrintException.Reason#CONNECTION_LOST}（文書は送った扱い）にする。
   */
  private void finish(PrinterSocket socket) {
    try {
      socket.finishOutput();
      socket.awaitClose(settings.closeWait());
    } catch (IOException error) {
      throw socket.failure(error, true, "送信の終わりの確認");
    }
  }
}
