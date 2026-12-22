package example.businessapp.forms;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import example.businessapp.AppProperties;
import java.nio.file.Path;
import java.util.List;
import java.util.NoSuchElementException;
import org.springframework.stereotype.Component;

/**
 * 帳票の一覧（samples/catalog.json）。どの帳票の、どの版を業務で使うか（publishedVersion）はここで決まる。
 * ファイルは使うたびに読み直す。一覧と帳票定義を置き換えれば、サーバを起動し直さずに版を切り替えられる。
 */
@Component
public class FormCatalog {

  private final Path formsDir;

  public FormCatalog(AppProperties properties) {
    this.formsDir = properties.formsDir();
  }

  /** 一覧の1つの帳票。 */
  public record Form(String id, String title, int publishedVersion, JsonObject json) {}

  /** 版を決めた帳票定義。file は帳票の置き場からの相対パス（画面はこのパスで同じファイルを読む）。 */
  public record Resolved(String id, int version, String title, String file, FormDefinition definition) {}

  public Form form(String id) {
    JsonObject catalog = JsonObject.of(Json.read(formsDir.resolve("catalog.json")));
    for (JsonObject form : catalog.objects("forms")) {
      if (form.string("id").equals(id)) {
        return new Form(id, form.string("title"), form.integer("publishedVersion", 1), form);
      }
    }
    throw new NoSuchElementException("帳票「" + id + "」は一覧（catalog.json）にありません");
  }

  /**
   * 帳票定義を読む。version が null なら業務で使う版（publishedVersion）。
   *
   * @throws IllegalStateException 定義の id・version が一覧と食い違うとき（ApiErrors が 409 にする。
   *     リクエストの指定の誤りではなく、サーバ側の一覧と定義の不整合なので、400 や 404 にはしない）
   */
  public Resolved definition(String id, Integer version) {
    Form form = form(id);
    int wanted = version == null ? form.publishedVersion() : version;
    for (JsonObject entry : form.json().objects("versions")) {
      if (entry.integer("version", 0) == wanted) {
        String file = entry.string("file");
        FormDefinition definition = DefinitionLoader.load(inside(file));
        // 版を上げたのに定義の version を直し忘れた、別の帳票のファイルを指した、といった一覧の誤りを
        // 黙って別の帳票・版として使わないよう、派生定義を重ねたあとの id と version を一覧と突き合わせる。
        if (!definition.id().equals(id) || definition.version() != wanted) {
          throw new IllegalStateException(
              "一覧（catalog.json）では「" + id + "」の第" + wanted + "版ですが、" + file
                  + " の中身は「" + definition.id() + "」の第" + definition.version() + "版です");
        }
        return new Resolved(id, wanted, form.title(), file, definition);
      }
    }
    throw new NoSuchElementException("帳票「" + id + "」の第" + wanted + "版は一覧にありません");
  }

  /** 試し刷り用の印字データ（一覧の datasets）。 */
  public List<FormData> dataset(String id, String datasetId) {
    for (JsonObject entry : form(id).json().objects("datasets")) {
      if (entry.string("id").equals(datasetId)) {
        return FormData.listFromFile(inside(entry.string("file")));
      }
    }
    throw new NoSuchElementException("帳票「" + id + "」に印字データ「" + datasetId + "」はありません");
  }

  /** 帳票の置き場の中のファイル。外を指すパス（../ など）は断る。 */
  private Path inside(String relative) {
    Path file = formsDir.resolve(relative).normalize();
    if (!file.startsWith(formsDir)) {
      throw new IllegalArgumentException("帳票の置き場の外のファイルは読めません: " + relative);
    }
    return file;
  }
}
