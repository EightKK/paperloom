package example.businessapp.labels;

import java.nio.file.Path;

/**
 * ラベルの設定一式：データ項目（カタログと派生項目）、帳票定義の置き場、割り当てのマスタ。
 * 読み直すときは新しい LabelSetup を作り、{@link LabelSetupCheck} を通ったものだけに入れ替える。
 *
 * @param items ラベルに渡せるデータ項目
 * @param forms 帳票定義
 * @param assignments どの出荷にどのラベルを貼るか
 */
public record LabelSetup(DataItems items, FormRegistry forms, LabelAssignments assignments) {

  /**
   * フォルダから読む。
   *
   * @param formsDirectory 帳票定義（*.json）のフォルダ
   * @param configDirectory label-assignments.json と derived-items.json のフォルダ
   */
  public static LabelSetup load(Path formsDirectory, Path configDirectory, DataItemCatalog catalog) {
    return new LabelSetup(
        new DataItems(catalog, DerivedItems.load(configDirectory.resolve("derived-items.json"))),
        FormRegistry.scan(formsDirectory),
        LabelAssignments.load(configDirectory.resolve("label-assignments.json")));
  }
}
