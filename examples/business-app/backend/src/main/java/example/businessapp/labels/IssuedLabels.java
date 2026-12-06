package example.businessapp.labels;

import java.util.List;

/**
 * 1つの出荷のラベルを作った結果。
 *
 * @param labels 箱ごとに使ったラベル
 * @param pdf すべての箱のラベル（箱の順）
 */
public record IssuedLabels(String shipmentNo, List<IssuedLabel> labels, byte[] pdf) {

  /** 箱1つに使ったラベル。 */
  public record IssuedLabel(String packageNo, String formId, int version, String title, String printer, int assignmentRow) {}
}
