package dev.paperloom.print;

import java.util.Objects;

/**
 * ネットワークにつながったプリンタ・複合機の1台。印刷する文書（PDF など）を、ドライバや印刷ダイアログを通さずに送る。
 *
 * <pre>{@code
 * NetworkPrinter printer = NetworkPrinter.of("ipp://192.168.1.20/ipp/print");
 * PrintOptions options = PrintOptions.builder().copies(2).sides(PrintOptions.Sides.TWO_SIDED_LONG_EDGE).build();
 * PrintReceipt receipt = printer.print(PrintDocument.pdf(pdf), options);
 * }</pre>
 *
 * <p>送り方（プロトコル）は URI の先頭で選ぶ（{@link PrinterAddress}）。どれで送っても呼び出し方は同じなので、
 * プリンタの URI をマスタに持てば、業務の処理を変えずに送り先を足せる。
 *
 * <p>送り先は、利用側のアプリが設定から渡す。帳票定義や印字データのような外から差し替えられる値で
 * 決めてはいけない（社内のほかの機器へ通信させられるため）。
 *
 * <p>実装は送るたびに接続し、1つを複数のスレッドから同時に使える。{@link IppPrinter} は、プリンタが対応する IPP の
 * 版（古いプリンタへ 1.1 で送り直したこと）を覚えるが、それも複数のスレッドから使ってよい。アプリのテストでは、
 * この型を実装した代わりのものに差し替えられる。
 */
public interface NetworkPrinter {

  /** URI の送り先を、既定の接続の設定（{@link PrintSettings#DEFAULT}）で使う。 */
  static NetworkPrinter of(String uri) {
    return of(uri, PrintSettings.DEFAULT);
  }

  /**
   * URI の送り先を使う。ここでは通信しない。
   *
   * @param uri プリンタの URI（{@link PrinterAddress#parse} の形）
   * @param settings 接続の設定
   * @throws IllegalArgumentException URI の形が誤っている
   * @throws NullPointerException 接続の設定が null
   */
  static NetworkPrinter of(String uri, PrintSettings settings) {
    Objects.requireNonNull(settings, "settings");
    PrinterAddress address = PrinterAddress.parse(uri);
    return switch (address.protocol()) {
      case IPP -> new IppPrinter(address, settings);
      case RAW -> new RawPrinter(address, settings);
      case LPR -> new LprPrinter(address, settings);
    };
  }

  /** 送り先。 */
  PrinterAddress address();

  /**
   * 文書を送って印刷させる。プリンタが受け取ったところで戻る（紙が出るのは待たない）。
   *
   * @throws PrintException 送れなかった、またはプリンタが断った。{@link PrintException#documentSent()} が true なら、
   *     印刷されたかもしれない
   */
  PrintReceipt print(PrintDocument document, PrintOptions options);

  /** 指定なし（プリンタの既定）で印刷させる。 */
  default PrintReceipt print(PrintDocument document) {
    return print(document, PrintOptions.DEFAULT);
  }

  /**
   * プリンタの今の状態を問い合わせる。IPP では状態・理由（紙切れなど）・印刷できる形式が分かる。Raw と LPR では
   * 接続できることだけを確かめ、状態は {@link PrinterState#UNKNOWN} になる。
   *
   * @throws PrintException 接続できない、または応答を読めない
   */
  PrinterStatus status();
}
