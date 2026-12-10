package example.businessapp;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
  private final List<PrinterSetting> printers;

  /**
   * @param formsDir 帳票定義・画像・見本データ・カタログの置き場。画面（ブラウザ）とサーバの PDF の両方がここを使う
   * @param dataDir 業務のデータ（製造実行システムの模擬のデータ、ラベルの割り当てのマスタなど）
   * @param fontsDir 帳票の書体（TTF）。サーバで PDF を作るときだけ使う
   * @param workDir 作例の操作で書き換える作業用のフォルダ（ラベルの設定の写し）
   * @param printers プリンタの名前と URI（business-app.printers[番号].name と .uri）。書かなければ null（プリンタなし）
   */
  public AppProperties(String formsDir, String dataDir, String fontsDir, String workDir, List<PrinterSetting> printers) {
    this.formsDir = absolute(formsDir);
    this.dataDir = absolute(dataDir);
    this.fontsDir = absolute(fontsDir);
    this.workDir = absolute(workDir);
    // 要素が null のことがある（business-app.printers[0]= のように中身を書かなかったとき）ので、List.copyOf は使わない。
    this.printers = printers == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(printers));
  }

  /**
   * プリンタ1台の設定（business-app.printers[番号].name と .uri）。
   *
   * <p>名前を、設定の名前（business-app.printers.名前=URI）ではなく値として書く。Spring の緩い結び付け（relaxed
   * binding）は、Map の鍵にする設定の名前から日本語などの文字を落とし、大文字と小文字をそろえるため、
   * 「事務所」が消える・「2階_複合機」が「2_」になる・label と LABEL が同じ送り先になる、といったことが黙って起きる。
   * 値なら、書いたとおりに届く。名前の確かめは Printers が起動したときに行う。
   *
   * @param name 画面と API で選ぶ名前
   * @param uri プリンタの URI
   */
  public record PrinterSetting(String name, String uri) {}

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

  /** プリンタの設定。設定に書いた順（番号の順）で、書き換えられない。 */
  public List<PrinterSetting> printers() {
    return printers;
  }
}
