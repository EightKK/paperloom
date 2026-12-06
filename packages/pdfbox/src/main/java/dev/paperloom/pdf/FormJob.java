package dev.paperloom.pdf;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import java.util.List;
import java.util.Objects;

/**
 * 1つの PDF にまとめる帳票の1つ分。{@link PaperloomPdf#renderAll} に並べて渡す。
 *
 * @param definition 帳票定義
 * @param records 印字データ
 * @param labelSkip labelSheet の帳票で、1枚目の用紙の使用済みの面の数（それ以外の帳票では使わない）
 */
public record FormJob(FormDefinition definition, List<FormData> records, int labelSkip) {

  public FormJob {
    Objects.requireNonNull(definition, "definition");
    records = List.copyOf(records);
    if (labelSkip < 0) {
      throw new IllegalArgumentException("labelSkip は 0 以上にしてください");
    }
  }

  /** 使用済みの面がない（labelSkip が 0 の）帳票。 */
  public static FormJob of(FormDefinition definition, List<FormData> records) {
    return new FormJob(definition, records, 0);
  }
}
