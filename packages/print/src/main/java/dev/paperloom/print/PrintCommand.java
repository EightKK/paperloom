package dev.paperloom.print;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * コマンドラインから、実際のプリンタへ文書を送る（プリンタとの接続の確認用）。
 *
 * <pre>
 * java -cp ... dev.paperloom.print.PrintCommand プリンタのURI ファイル
 *     [--format MIME]                    … 文書の形式。省くと、.pdf は application/pdf、ほかは application/octet-stream
 *     [--copies 部数] [--sides one-sided|two-sided-long-edge|two-sided-short-edge]
 *     [--color auto|color|monochrome] [--scaling none|fit|auto]
 *     [--media 用紙の名前 | --media-size 幅x高さ(mm) [--media-source 給紙口]]
 *     [--job-name 名前] [--user-name 名前] [--strict]
 *     [--connect-timeout 秒] [--response-timeout 秒]
 * java -cp ... dev.paperloom.print.PrintCommand プリンタのURI --status
 * </pre>
 *
 * <p>終了コードは、0 が成功（送れた、または状態を表示した）、1 が送れなかった・プリンタが断った
 * （{@link PrintException}）、2 が使い方の誤り（知らない指定、値の誤り、同じ指定の繰り返し、--status と印刷の指定の
 * 組み合わせ、URI の誤り、読めないファイル）。
 * 引数の読み方は {@link PrintArguments}。
 *
 * <p>文書を送り始めた後の失敗（{@link PrintException#documentSent()}）では、印刷されたかもしれないことを知らせる。
 */
public final class PrintCommand {

  static final int EXIT_OK = 0;
  static final int EXIT_FAILED = 1;
  static final int EXIT_USAGE = 2;

  /**
   * 読めるファイルの大きさの上限。文書はバイトの配列で持つので、JVM が作れる配列の長さ（Integer.MAX_VALUE より少し
   * 短い）までにする。超えると OutOfMemoryError になるので、読む前に使い方の誤りにする。
   */
  static final long MAX_FILE_BYTES = Integer.MAX_VALUE - 8;

  private PrintCommand() {}

  public static void main(String[] arguments) {
    System.exit(run(arguments, System.out, System.err));
  }

  /**
   * コマンドを実行する。テストから終了コードを確かめられるよう、プロセスは終わらせない。
   *
   * @param out 結果を書き出す先
   * @param err 失敗と使い方を書き出す先
   * @return 終了コード
   */
  static int run(String[] arguments, PrintStream out, PrintStream err) {
    return run(arguments, out, err, MAX_FILE_BYTES);
  }

  /** @param maxFileBytes 読めるファイルの大きさの上限（テストで小さくする） */
  static int run(String[] arguments, PrintStream out, PrintStream err, long maxFileBytes) {
    PrintArguments parsed;
    try {
      parsed = PrintArguments.parse(arguments);
    } catch (IllegalArgumentException error) {
      return usageError(err, error.getMessage());
    }
    PrintDocument document = null;
    if (!parsed.status()) {
      try {
        document = PrintDocument.of(read(parsed.file(), maxFileBytes), parsed.format());
      } catch (IOException | IllegalArgumentException error) {
        return usageError(err, "ファイルを読めません：" + parsed.file() + "（" + error.getMessage() + "）");
      }
    }
    NetworkPrinter printer = NetworkPrinter.of(parsed.address().uri(), parsed.settings());
    try {
      if (parsed.status()) {
        showStatus(out, parsed.address(), printer.status());
      } else {
        showReceipt(out, printer.print(document, parsed.options()));
      }
      return EXIT_OK;
    } catch (PrintException error) {
      showFailure(err, error);
      return EXIT_FAILED;
    }
  }

  /**
   * ファイルを読む。通常のファイルでなければ（/dev/zero のように終わりのないもの、ディレクトリなど）読まない。
   * 読んでいるあいだに大きくなっても、上限を超えたところで読むのをやめる。
   *
   * @throws IllegalArgumentException 通常のファイルでない、または大きすぎる
   */
  private static byte[] read(Path file, long maxBytes) throws IOException {
    if (!Files.isRegularFile(file)) {
      throw new IllegalArgumentException("ない、または通常のファイルではありません");
    }
    if (Files.size(file) > maxBytes) {
      throw new IllegalArgumentException("大きすぎます。" + maxBytes + " バイトまでです");
    }
    try (InputStream in = Files.newInputStream(file)) {
      byte[] data = in.readNBytes(Math.toIntExact(maxBytes) + 1);
      if (data.length > maxBytes) {
        throw new IllegalArgumentException("大きすぎます。" + maxBytes + " バイトまでです");
      }
      return data;
    }
  }

  private static int usageError(PrintStream err, String message) {
    err.println(message);
    err.println(PrintArguments.USAGE);
    return EXIT_USAGE;
  }

  private static void showReceipt(PrintStream out, PrintReceipt receipt) {
    out.println("送りました：" + receipt.printer().uri());
    receipt.job().ifPresent(job ->
        out.println("ジョブ：" + job.id() + "（状態：" + job.state() + reasons(job.stateReasons()) + "）"));
    receipt.ignoredAttributes().forEach(name -> out.println("警告：プリンタは指定「" + name + "」を守れませんでした"));
  }

  private static void showStatus(PrintStream out, PrinterAddress address, PrinterStatus status) {
    out.println("プリンタ：" + address.uri());
    out.println("状態：" + status.state());
    out.println("状態の理由：" + (status.stateReasons().isEmpty() ? "なし" : String.join("、", status.stateReasons())));
    out.println("受け付け：" + (status.acceptingJobs() ? "はい" : "いいえ"));
    out.println("機種：" + (status.makeAndModel().isEmpty() ? "不明" : status.makeAndModel()));
    List<String> formats = status.documentFormats();
    out.println("印刷できる形式：" + (formats.isEmpty() ? "不明" : String.join("、", formats)));
  }

  private static void showFailure(PrintStream err, PrintException error) {
    err.println("印刷できませんでした：" + error.getMessage());
    err.println("理由：" + error.reason());
    if (error.documentSent()) {
      err.println("警告：文書を送り始めた後の失敗なので、印刷されたかもしれません。プリンタを確かめてから、送り直してください");
    }
  }

  private static String reasons(List<String> reasons) {
    return reasons.isEmpty() ? "" : "、理由：" + String.join("、", reasons);
  }
}
