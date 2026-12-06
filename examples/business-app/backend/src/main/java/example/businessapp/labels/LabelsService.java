package example.businessapp.labels;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.paperloom.pdf.definition.FormData;
import example.businessapp.AppProperties;
import example.businessapp.forms.PdfRenderer;
import example.businessapp.labels.business.SampleBusinessData;
import example.businessapp.labels.business.Shipment;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * 得意先ごとのラベル。業務の処理（{@link LabelIssuer}）は得意先を知らず、帳票定義と割り当てのマスタで決まる。
 *
 * <p>作例では、帳票定義（forms/labels）とマスタ（data/labels）を作業用のフォルダに写して使う。
 * 「得意先 E を足す」操作は、写しにファイルとマスタの行を足して読み直す（元のファイルは変えない）。
 */
@Service
public class LabelsService {

  private static final ObjectMapper JSON = new ObjectMapper();

  /** 作業用のフォルダの段階。 */
  public enum Stage { INITIAL, CUSTOMER_E_ADDED, BROKEN_ADDED }

  private final Path sourceForms;
  private final Path sourceConfig;
  private final Path workForms;
  private final Path workConfig;
  private final SampleBusinessData data = new SampleBusinessData();
  private final DataItemCatalog catalog = DataItemCatalog.standard();
  private final LabelIssuer issuer;
  private Stage stage = Stage.INITIAL;
  private List<LabelSetupCheck.Problem> lastProblems;
  private boolean lastReloadRefused;

  public LabelsService(AppProperties properties, PdfRenderer renderer) {
    this.sourceForms = properties.formsDir().resolve("labels");
    this.sourceConfig = properties.dataDir().resolve("labels");
    this.workForms = properties.workDir().resolve("labels/forms");
    this.workConfig = properties.workDir().resolve("labels/config");
    copyOriginals();
    LabelSetup setup = load();
    this.lastProblems = LabelSetupCheck.check(setup);
    this.issuer = new LabelIssuer(data, renderer, setup);
  }

  private LabelSetup load() {
    return LabelSetup.load(workForms, workConfig, catalog);
  }

  // ---- 出荷とラベル ----

  /** 出荷の一覧の1行。forms は、箱ごとに使うラベルの帳票（重なりを除く）。 */
  public record ShipmentSummary(
      String shipmentNo, String customer, String shipTo, String shippedOn, int packages, List<String> forms, String error) {}

  public synchronized List<ShipmentSummary> shipments() {
    List<ShipmentSummary> rows = new ArrayList<>();
    for (String shipmentNo : data.shipmentNumbers()) {
      Shipment shipment = data.shipment(shipmentNo);
      List<String> forms = new ArrayList<>();
      String error = null;
      try {
        issuer.prepare(shipmentNo).labels().stream()
            .map(label -> label.formId() + " 第" + label.version() + "版")
            .distinct()
            .forEach(forms::add);
      } catch (RuntimeException failure) {
        error = failure.getMessage();
      }
      rows.add(new ShipmentSummary(shipmentNo, data.customer(shipment.customerCode()).name(),
          data.shipTo(shipment.shipToCode()).name(), shipment.shippedOn().toString(), shipment.packages().size(),
          forms, error));
    }
    data.takeReadCounts();
    return rows;
  }

  /** 画面に渡すラベル。帳票定義は、派生定義を重ねた後の形で渡す（画面はそのまま検証して描く）。 */
  public record LabelGroup(String formId, int version, String title, Map<String, Object> definition, List<FormData> records) {}

  /**
   * 出荷のラベルの印字データ。
   *
   * @param reads 印字データを作るために読んだ業務のデータ（種類ごとの回数）。帳票が使わないデータは読まない
   */
  public record ShipmentLabels(
      String shipmentNo, List<IssuedLabels.IssuedLabel> labels, List<LabelGroup> groups, Map<String, Integer> reads) {}

  public synchronized ShipmentLabels labels(String shipmentNo) {
    data.takeReadCounts();
    LabelIssuer.PreparedLabels prepared = issuer.prepare(shipmentNo);
    Map<String, Integer> reads = data.takeReadCounts();
    List<LabelGroup> groups = prepared.groups().stream()
        .map(group -> new LabelGroup(group.form().id(), group.form().version(), group.form().definition().title(),
            group.form().definition().json().asMap(), group.records()))
        .toList();
    return new ShipmentLabels(shipmentNo, prepared.labels(), groups, reads);
  }

  /** 出荷のすべての箱のラベルを1つの PDF にする（箱ごとに帳票が違ってもよい）。 */
  public synchronized byte[] pdf(String shipmentNo) {
    byte[] pdf = issuer.issue(shipmentNo).pdf();
    data.takeReadCounts();
    return pdf;
  }

  // ---- 設定（帳票定義・マスタ・データ項目） ----

  /** ラベルの設定の一覧。画面の「設定」に出す。 */
  public record SetupView(
      Stage stage,
      boolean lastReloadRefused,
      List<FormEntry> forms,
      List<LabelAssignments.Assignment> assignments,
      List<DataItem> valueItems,
      List<DataItem> listItems,
      List<DataItem> derivedItems,
      List<LabelSetupCheck.Problem> problems) {}

  public record FormEntry(String id, int version, String title, String file) {}

  public record DataItem(String key, String type, String description) {}

  public synchronized SetupView setup() {
    LabelSetup current = issuer.setup();
    List<FormEntry> forms = current.forms().entries().stream()
        .map(entry -> new FormEntry(entry.id(), entry.version(), entry.definition().title(),
            entry.file().getFileName().toString()))
        .sorted(Comparator.comparing(FormEntry::id).thenComparing(FormEntry::version))
        .toList();
    List<DataItem> values = current.items().catalog().values().values().stream()
        .map(item -> new DataItem(item.key(), item.type().name(), item.description()))
        .toList();
    List<DataItem> lists = current.items().catalog().lists().values().stream()
        .map(item -> new DataItem(item.key(), "LIST", item.description() + "（列: "
            + String.join("・", item.fields().keySet()) + "）"))
        .toList();
    List<DataItem> derived = current.items().derived().items().values().stream()
        .map(item -> new DataItem(item.key(), "STRING", item.description() + "　" + item.template()))
        .toList();
    return new SetupView(stage, lastReloadRefused, forms, current.assignments().rows(), values, lists, derived,
        lastProblems);
  }

  /**
   * 得意先 E のラベルを足す：帳票定義のファイルを1つ置き、マスタに1行、派生項目を1つ足して読み直す。
   * 業務の処理（コード）は変えない。
   *
   * <p>足した後にもう一度呼ばれても（ボタンの2回押しなど）、何もせずに今の設定を返す。2回足すとマスタに
   * 同じ条件の行が重なり、それ以降の読み直しが「元に戻す」まで断られ続けるため。
   */
  public synchronized SetupView addCustomerE() {
    if (stage != Stage.INITIAL) {
      return setup();
    }
    Path additions = sourceConfig.resolve("additions");
    copy(additions.resolve("customerE_partsTag-v1.json"), workForms.resolve("customerE_partsTag-v1.json"));
    appendAssignment(workConfig.resolve("label-assignments.json"), additions.resolve("assignment-E.json"));
    addDerivedItems(workConfig.resolve("derived-items.json"), additions.resolve("derived-items-E.json"));
    reload(Stage.CUSTOMER_E_ADDED);
    return setup();
  }

  /**
   * 誤りのある帳票定義（得意先 E の第2版）を置いて読み直す。読み直しは断られ、今の設定のまま使い続ける。
   * 置いた後にもう一度呼ばれても、何もせずに今の設定を返す。
   *
   * @throws IllegalStateException 得意先 E のラベルをまだ足していないとき（第1版のない第2版になり、
   *     画面の操作の順番と合わなくなるため）
   */
  public synchronized SetupView addBrokenDefinition() {
    if (stage == Stage.BROKEN_ADDED) {
      return setup();
    }
    if (stage != Stage.CUSTOMER_E_ADDED) {
      throw new IllegalStateException("先に得意先 E のラベルを足してください");
    }
    copy(sourceConfig.resolve("additions/broken/customerE_partsTag-v2.json"),
        workForms.resolve("customerE_partsTag-v2.json"));
    reload(Stage.BROKEN_ADDED);
    return setup();
  }

  /** 作業用のフォルダを元に戻して読み直す。 */
  public synchronized SetupView reset() {
    copyOriginals();
    reload(Stage.INITIAL);
    return setup();
  }

  private void reload(Stage next) {
    lastProblems = issuer.replaceSetup(load());
    lastReloadRefused = LabelSetupCheck.hasErrors(lastProblems);
    stage = next;
  }

  // ---- ファイルの操作（実際のシステムでは、帳票定義の置き場への登録と、マスタの画面からの登録にあたる） ----

  private void copyOriginals() {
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
