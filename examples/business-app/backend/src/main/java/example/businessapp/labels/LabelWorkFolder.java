package example.businessapp.labels;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import example.businessapp.AppProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * ラベルの設定（帳票定義とマスタ）を置く作業用のフォルダ。作例では、元のファイル（samples/labels と data/labels）を
 * 写して使い、画面の操作（得意先 E を足す、誤りのある帳票定義を置く）は写しだけを書き換える（元のファイルは変えない）。
 *
 * <p>実際のシステムでは、帳票定義の置き場への登録と、マスタの画面からの登録にあたる。
 */
final class LabelWorkFolder {

  private static final ObjectMapper JSON = new ObjectMapper();

  private final Path sourceForms;
  private final Path sourceConfig;
  private final Path workForms;
  private final Path workConfig;

  LabelWorkFolder(AppProperties properties) {
    this.sourceForms = properties.formsDir().resolve("labels");
    this.sourceConfig = properties.dataDir().resolve("labels");
    this.workForms = properties.workDir().resolve("labels/forms");
    this.workConfig = properties.workDir().resolve("labels/config");
  }

  /** 作業用のフォルダの設定を読む。 */
  LabelSetup load(DataItemCatalog catalog) {
    return LabelSetup.load(workForms, workConfig, catalog);
  }

  /** 作業用のフォルダを空にして、元のファイルを写し直す。 */
  void reset() {
    try {
      for (Path directory : List.of(workForms, workConfig)) {
        if (Files.exists(directory)) {
          try (Stream<Path> files = Files.walk(directory)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
              Files.delete(file);
            }
          }
        }
        Files.createDirectories(directory);
      }
      try (Stream<Path> files = Files.list(sourceForms)) {
        for (Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
          copy(file, workForms.resolve(file.getFileName()));
        }
      }
      copy(sourceConfig.resolve("label-assignments.json"), workConfig.resolve("label-assignments.json"));
      copy(sourceConfig.resolve("derived-items.json"), workConfig.resolve("derived-items.json"));
    } catch (IOException error) {
      throw new UncheckedIOException("ラベルの設定を作業用のフォルダに写せません", error);
    }
  }

  /** 得意先 E のラベル：帳票定義のファイルを1つ置き、マスタに1行、派生項目を1つ足す。 */
  void addCustomerE() {
    Path additions = sourceConfig.resolve("additions");
    copy(additions.resolve("customerE_partsTag-v1.json"), workForms.resolve("customerE_partsTag-v1.json"));
    appendAssignment(workConfig.resolve("label-assignments.json"), additions.resolve("assignment-E.json"));
    addDerivedItems(workConfig.resolve("derived-items.json"), additions.resolve("derived-items-E.json"));
  }

  /** 誤りのある帳票定義（得意先 E の第2版）を置く。 */
  void addBrokenDefinition() {
    copy(sourceConfig.resolve("additions/broken/customerE_partsTag-v2.json"),
        workForms.resolve("customerE_partsTag-v2.json"));
  }

  private static void copy(Path from, Path to) {
    try {
      Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  /** マスタに行を足す。最後の行（すべての得意先に使う既定のラベル）の前に入れる。 */
  private static void appendAssignment(Path masterFile, Path rowFile) {
    try {
      ObjectNode master = (ObjectNode) JSON.readTree(masterFile.toFile());
      ArrayNode rows = (ArrayNode) master.get("assignments");
      rows.insert(rows.size() - 1, JSON.readTree(rowFile.toFile()));
      JSON.writerWithDefaultPrettyPrinter().writeValue(masterFile.toFile(), master);
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  private static void addDerivedItems(Path derivedFile, Path additionFile) {
    try {
      ObjectNode derived = (ObjectNode) JSON.readTree(derivedFile.toFile());
      ObjectNode items = (ObjectNode) derived.get("items");
      JSON.readTree(additionFile.toFile()).path("items").properties()
          .forEach(entry -> items.set(entry.getKey(), entry.getValue()));
      JSON.writerWithDefaultPrettyPrinter().writeValue(derivedFile.toFile(), derived);
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }
}
