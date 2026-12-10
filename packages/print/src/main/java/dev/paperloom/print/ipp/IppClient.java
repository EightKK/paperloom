package dev.paperloom.print.ipp;

import dev.paperloom.print.PrintException;
import dev.paperloom.print.PrintException.Reason;
import dev.paperloom.print.PrintSettings;
import dev.paperloom.print.PrinterAddress;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 1台のプリンタと IPP の操作をやりとりする。版の取り決め・要求の番号・失敗の応答の例外への変換を受け持つ。
 *
 * <p>まず IPP 2.0 で送り、プリンタが版に対応しないと答えたら（server-error-version-not-supported）1.1 で1度だけ送り直す。
 * 1.1 で通ったら覚えておき、以後は初めから 1.1 で送る（古い機種で、毎回2度送らないため）。
 *
 * <p>複数のスレッドから同時に使える。覚えた版はただの控えで、古い値を読んでも送り直しが1度増えるだけなので、
 * volatile で足りる。
 */
public final class IppClient {

  private final PrinterAddress address;
  private final IppTransport transport;
  private final AtomicInteger lastRequestId = new AtomicInteger();
  private volatile int version = IppMessage.VERSION_2_0;

  /** 送り先と接続の設定。ここでは通信しない。 */
  public IppClient(PrinterAddress address, PrintSettings settings) {
    this.address = address;
    this.transport = new IppTransport(address, settings);
  }

  /**
   * 操作を送り、成功の応答を返す。
   *
   * @param operationId 操作の番号（{@link IppOperation}）
   * @param groups 要求の属性のグループ
   * @param document 属性の後ろに続ける文書（Print-Job）。文書のない操作では null
   * @throws PrintException 送れなかった、応答を読めない、またはプリンタが失敗の状態を返した
   */
  public IppMessage send(int operationId, List<IppGroup> groups, byte[] document) {
    int tried = version;
    IppMessage response = exchange(tried, operationId, groups, document);
    if (response.code() == IppStatus.SERVER_ERROR_VERSION_NOT_SUPPORTED && tried != IppMessage.VERSION_1_1) {
      response = exchange(IppMessage.VERSION_1_1, operationId, groups, document);
      if (response.code() != IppStatus.SERVER_ERROR_VERSION_NOT_SUPPORTED) {
        version = IppMessage.VERSION_1_1;
      }
    }
    if (!IppStatus.isSuccess(response.code())) {
      throw IppStatus.failure(response, address.uri(), document != null);
    }
    return response;
  }

  private IppMessage exchange(int requestVersion, int operationId, List<IppGroup> groups, byte[] document) {
    IppMessage request = new IppMessage(requestVersion, operationId, nextRequestId(), groups);
    byte[] body = transport.post(IppEncoder.encode(request), document);
    try {
      return IppDecoder.decode(body);
    } catch (PrintException error) {
      // HTTP では受け付けたのに IPP として読めない応答では、プリンタが文書をどう扱ったか分からない。
      throw new PrintException(Reason.INVALID_RESPONSE, document != null,
          "プリンタの応答を IPP として読めません：" + address.uri() + "（" + error.getMessage() + "）", error);
    }
  }

  /** 要求の番号。正の数で増えていけばよく（RFC 8011 4.1.1）、上限に来たら 1 に戻す。 */
  private int nextRequestId() {
    return lastRequestId.updateAndGet(id -> id == Integer.MAX_VALUE ? 1 : id + 1);
  }
}
