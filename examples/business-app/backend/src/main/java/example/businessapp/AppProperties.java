package example.businessapp;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 置き場の設定（application.properties の business-app.*）。相対パスはサーバを起動したフォルダから。
 */
@ConfigurationProperties("business-app")
public final class AppProperties {

  private final Path formsDir;
  private final Path dataDir;
  private final Path fontsDir;
  private final Path workDir;
  private final SortedMap<String, String> printers;

  /**
   * @param formsDir 帳票定義・画像・見本データ・カタログの置き場。画面（ブラウザ）とサーバの PDF の両方がここを使う
   * @param dataDir 業務のデータ（製造実行システムの模擬のデータ、ラベルの割り当てのマスタなど）
   * @param fontsDir 帳票の書体（TTF）。サーバで PDF を作るときだけ使う
   * @param workDir 作例の操作で書き換える作業用のフォルダ（ラベルの設定の写し）
   * @param printers プリンタの名前と URI（business-app.printers.名前=URI）。書かなければ null（プリンタなし）
   */
  public AppProperties(String formsDir, String dataDir, String fontsDir, String workDir, Map<String, String> printers) {
    this.formsDir = absolute(formsDir);
    this.dataDir = absolute(dataDir);
    this.fontsDir = absolute(fontsDir);
    this.workDir = absolute(workDir);
    // 名前の順に並べる。画面の選択肢と API の一覧が、設定を読んだ順（実行環境で変わりうる）に左右されないようにするため。
    this.printers = Collections.unmodifiableSortedMap(new TreeMap<>(printers == null ? Map.of() : printers));
  }

  private static Path absolute(String path) {
    return Path.of(path).toAbsolutePath().normalize();
  }

  public Path formsDir() {
    return formsDir;
  }

  public Path dataDir() {
    return dataDir;
  }

  public Path fontsDir() {
    return fontsDir;
  }

  public Path workDir() {
    return workDir;
  }

  /** プリンタの名前と URI。名前の順で、書き換えられない。 */
  public SortedMap<String, String> printers() {
    return printers;
  }
}
