package example.businessapp.shopfloor;

import dev.paperloom.pdf.FormJob;
import dev.paperloom.pdf.RenderOptions;
import dev.paperloom.pdf.definition.FormData;
import example.businessapp.forms.FormCatalog;
import example.businessapp.forms.PdfRenderer;
import example.businessapp.shopfloor.MesData.Operation;
import example.businessapp.shopfloor.MesData.ProductionOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 工程管理票と作業指示書。業務の処理（どの指図・どの工程の帳票を、どうまとめるか）だけを書き、
 * 帳票の見た目は帳票定義に任せる。帳票定義は一覧（catalog.json）の業務で使う版を使う。
 *
 * <p>画面には印字データ（{@link DocumentData}）を返し、画面はそれを同じ帳票定義で描く。
 * PDF はここで作る。どちらも {@link ShopfloorFormData} の同じ変換を通るので、画面と PDF の中身は同じになる。
 */
@Component
public class ShopfloorDocuments {

  /** 工程管理票の帳票の id（一覧の id）。 */
  public static final String TRAVELER = "processTraveler";
  /** 作業指示書の帳票の id。 */
  public static final String INSTRUCTION = "workInstruction";

  /** 工程の QR の中身（OP:製造指図番号:工程番号）。工程番号は、int に収まる 9 桁まで。 */
  private static final Pattern SCAN_CODE = Pattern.compile("^OP:([^:]+):(\\d{1,9})$");

  private final FormCatalog catalog;
  private final PdfRenderer renderer;

  public ShopfloorDocuments(FormCatalog catalog, PdfRenderer renderer) {
    this.catalog = catalog;
    this.renderer = renderer;
  }

  /**
   * 画面に渡す帳票。画面は definitionFile の帳票定義を読み、records を描く。
   *
   * @param definitionFile 帳票の置き場からの相対パス
   * @param operation 作業指示書の工程（工程管理票と、全工程のときは null）
   */
  public record DocumentData(
      String formId, int version, String title, String definitionFile, List<FormData> records, OperationRef operation) {}

  /** 工程の番号と名前。 */
  public record OperationRef(int seq, String name) {
    static OperationRef of(Operation op) {
      return new OperationRef(op.seq(), op.name());
    }
  }

  /** 工程管理票の印字データ。 */
  public DocumentData travelerData(MesData mes, String orderNo) {
    ProductionOrder order = mes.order(orderNo);
    FormCatalog.Resolved form = catalog.definition(TRAVELER, null);
    return new DocumentData(form.id(), form.version(), form.title(), form.file(),
        List.of(ShopfloorFormData.traveler(mes, order)), null);
  }

  /**
   * 作業指示書の印字データ。
   *
   * @param op current（作業中の工程。なければ次の工程、すべて完了なら最後の工程）・all（全工程）・工程番号
   */
  public DocumentData instructionData(MesData mes, String orderNo, String op) {
    ProductionOrder order = mes.order(orderNo);
    List<Operation> operations = operations(mes, order, op);
    FormCatalog.Resolved form = catalog.definition(INSTRUCTION, null);
    List<FormData> records = operations.stream().map(each -> ShopfloorFormData.instruction(mes, order, each)).toList();
    OperationRef ref = "all".equals(op) ? null : OperationRef.of(operations.getFirst());
    return new DocumentData(form.id(), form.version(), form.title(), form.file(), records, ref);
  }

  private static List<Operation> operations(MesData mes, ProductionOrder order, String op) {
    List<Operation> routing = mes.itemOf(order).routing();
    if (op == null || "current".equals(op)) {
      return List.of(mes.currentOperation(order).orElse(routing.getLast()));
    }
    if ("all".equals(op)) {
      return routing;
    }
    try {
      return List.of(mes.itemOf(order).operation(Integer.parseInt(op)));
    } catch (NumberFormatException error) {
      throw new IllegalArgumentException("工程は current・all・工程番号のどれかで指定してください: " + op, error);
    }
  }

  /** 工程管理票（指図1件）。 */
  public byte[] travelerPdf(MesData mes, String orderNo) {
    return render(travelerData(mes, orderNo), "工程管理票 " + orderNo);
  }

  /** 作業指示書（工程1つ、または全工程）。 */
  public byte[] instructionPdf(MesData mes, String orderNo, String op) {
    return instructionPdf(mes, orderNo, op, false);
  }

  /**
   * 作業指示書（工程1つ、または全工程）。
   *
   * @param strict 描けない部品が1つでもあれば PDF を作らない（RenderException）。プリンタへ直接送るときに使う。
   *     画面で開く PDF は人が見て確かめられるが、直接送ると、欠けた帳票がそのまま紙になって現場へ出るため
   */
  public byte[] instructionPdf(MesData mes, String orderNo, String op, boolean strict) {
    return render(instructionData(mes, orderNo, op), "作業指示書 " + orderNo, strict);
  }

  /**
   * 工程の QR（OP:指図:工程）を読む。指図と工程があることも確かめる。
   *
   * @throws IllegalArgumentException 工程の QR の形ではない
   * @throws java.util.NoSuchElementException 指図か工程がない
   */
  public ScanTarget readScan(MesData mes, String code) {
    Matcher matcher = SCAN_CODE.matcher(code.trim());
    if (!matcher.matches()) {
      throw new IllegalArgumentException("工程の QR ではありません: " + code);
    }
    String orderNo = matcher.group(1);
    Operation op = mes.itemOf(mes.order(orderNo)).operation(Integer.parseInt(matcher.group(2)));
    return new ScanTarget(orderNo, op.seq(), op.name());
  }

  /**
   * 工程の QR を読んだときの処理。読んだ工程の作業指示書を返す（ラインの端末で印刷する）。
   * 着手の記録など、実績の更新は製造実行システムの側で行う想定。
   */
  public ScanResult onScan(MesData mes, String code) {
    ScanTarget target = readScan(mes, code);
    return new ScanResult(target.orderNo(), target.seq(), target.operationName(),
        instructionPdf(mes, target.orderNo(), String.valueOf(target.seq())));
  }

  /**
   * 作業パック：工程管理票と、全工程の作業指示書を1つの PDF にする（ロットに添えて現場へ流す）。
   * 帳票定義が違う2種類を、renderAll で順に並べる。ページ番号は帳票ごとに数える。
   */
  public byte[] workPack(MesData mes, String orderNo) {
    DocumentData traveler = travelerData(mes, orderNo);
    DocumentData instructions = instructionData(mes, orderNo, "all");
    List<FormJob> jobs = List.of(
        FormJob.of(catalog.definition(TRAVELER, traveler.version()).definition(), traveler.records()),
        FormJob.of(catalog.definition(INSTRUCTION, instructions.version()).definition(), instructions.records()));
    return renderer.get().renderAll(jobs, options("作業パック " + orderNo).build());
  }

  /** 日次の一括出力：まだ完了していない指図すべての工程管理票を、1つの PDF にまとめる。 */
  public byte[] openTravelers(MesData mes) {
    List<FormData> records = new ArrayList<>();
    for (ProductionOrder order : mes.orders()) {
      if (!"DONE".equals(mes.orderStatusOf(order))) {
        records.add(ShopfloorFormData.traveler(mes, order));
      }
    }
    if (records.isEmpty()) {
      throw new IllegalStateException("未完了の製造指図はありません");
    }
    FormCatalog.Resolved form = catalog.definition(TRAVELER, null);
    return renderer.get().render(form.definition(), records, options("工程管理票（未完了の指図）").build());
  }

  private byte[] render(DocumentData data, String title) {
    return render(data, title, false);
  }

  private byte[] render(DocumentData data, String title, boolean strict) {
    FormCatalog.Resolved form = catalog.definition(data.formId(), data.version());
    return renderer.get().render(form.definition(), data.records(), options(title).strict(strict).build());
  }

  private static RenderOptions.Builder options(String title) {
    return RenderOptions.builder().title(title).author("製造実行システム");
  }

  /** 工程の QR で読んだ指図と工程。 */
  public record ScanTarget(String orderNo, int seq, String operationName) {}

  /** 工程の QR を読んだ結果。 */
  public record ScanResult(String orderNo, int seq, String operationName, byte[] pdf) {}

  /** 製造指図の作業中の工程（なければ空）。 */
  public static Optional<OperationRef> current(MesData mes, ProductionOrder order) {
    return mes.currentOperation(order).map(OperationRef::of);
  }
}
