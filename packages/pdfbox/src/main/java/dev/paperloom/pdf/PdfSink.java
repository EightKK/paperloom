package dev.paperloom.pdf;

import dev.paperloom.pdf.definition.FormData;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/**
 * {@link PaperloomPdf#renderEach} で、分けた PDF の書き出し先を開く関数。
 *
 * <pre>{@code
 * renderer.renderEach(definition, records, 1, options,
 *     (index, chunk) -> Files.newOutputStream(Path.of("out", "invoice-" + chunk.get(0).values().get("invoiceNo") + ".pdf")));
 * }</pre>
 */
@FunctionalInterface
public interface PdfSink {

  /**
   * 書き出し先を開く。返した出力先は、PDF を書き終えたら PaperloomPdf が閉じる。
   *
   * @param fileIndex 何番目の PDF か（0 から）
   * @param records その PDF に入る印字データ
   */
  OutputStream open(int fileIndex, List<FormData> records) throws IOException;
}
