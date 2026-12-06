package example.businessapp;

import java.nio.file.Path;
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

  /**
   * @param formsDir 帳票定義・画像・見本データ・カタログの置き場。画面（ブラウザ）とサーバの PDF の両方がここを使う
   * @param dataDir 業務のデータ（製造実行システムの模擬のデータ、ラベルの割り当てのマスタなど）
   * @param fontsDir 帳票の書体（TTF）。サーバで PDF を作るときだけ使う
   * @param workDir 作例の操作で書き換える作業用のフォルダ（ラベルの設定の写し）
   */
  public AppProperties(String formsDir, String dataDir, String fontsDir, String workDir) {
    this.formsDir = absolute(formsDir);
    this.dataDir = absolute(dataDir);
    this.fontsDir = absolute(fontsDir);
    this.workDir = absolute(workDir);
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
}
