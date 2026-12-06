package example.businessapp.labels;

import dev.paperloom.pdf.FormJob;
import dev.paperloom.pdf.PaperloomPdf;
import dev.paperloom.pdf.RenderOptions;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.validation.ValidationException;
import example.businessapp.labels.business.BusinessData;
import example.businessapp.labels.business.Shipment;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * 出荷のラベルを発行する（業務の処理）。
 *
 * <ol>
 *   <li>出荷の箱ごとに、割り当てのマスタからラベルの帳票を決める
 *   <li>帳票定義の inputs に書かれた項目だけを、データ項目から集めて印字データにする
 *   <li>箱の順に、すべての箱のラベルを1つの PDF にする（箱ごとに帳票が違ってもよい）
 * </ol>
 *
 * 得意先の名前も、得意先ごとの項目も、このクラスには出てこない。ラベルを足すときは、帳票定義（JSON）を
 * 置き、割り当てのマスタに行を足して、{@link #replaceSetup} で読み直すだけでよい。
 */
public final class LabelIssuer {

  private final BusinessData data;
  private final Supplier<PaperloomPdf> renderer;
  private final AtomicReference<LabelSetup> setup = new AtomicReference<>();

  /** 箱の順に並べた、帳票ごとのまとまり。続く箱が同じ帳票なら1つにまとめる。 */
  public record PreparedLabels(String shipmentNo, List<IssuedLabels.IssuedLabel> labels, List<Group> groups) {}

  /** 同じ帳票を使う、続いた箱の印字データ。 */
  public record Group(FormRegistry.Entry form, List<FormData> records) {}

  /**
   * @param renderer PDF を作るもの。PDF を作るときに初めて使う（画面の表示だけならフォントは要らない）
   * @throws IllegalStateException 最初の設定に誤りがあるとき
   */
  public LabelIssuer(BusinessData data, Supplier<PaperloomPdf> renderer, LabelSetup initialSetup) {
    this.data = data;
    this.renderer = renderer;
    List<LabelSetupCheck.Problem> problems = LabelSetupCheck.check(initialSetup);
    if (LabelSetupCheck.hasErrors(problems)) {
      throw new IllegalStateException("ラベルの設定に誤りがあります:\n" + join(problems));
    }
    setup.set(initialSetup);
  }

  /**
   * 設定を入れ替える（帳票定義やマスタを足したとき）。確かめて誤りがなければ入れ替え、誤りがあれば
   * 今の設定のまま使い続ける。どちらの場合も、見つけた問題（警告を含む）を返す。
   */
  public List<LabelSetupCheck.Problem> replaceSetup(LabelSetup candidate) {
    List<LabelSetupCheck.Problem> problems = LabelSetupCheck.check(candidate);
    if (!LabelSetupCheck.hasErrors(problems)) {
      setup.set(candidate);
    }
    return problems;
  }

  /** 今使っている設定。 */
  public LabelSetup setup() {
    return setup.get();
  }

  /**
   * 出荷のラベルの印字データを作る（PDF にはしない）。画面で表示するとき、ブラウザで印刷するときに使う。
   */
  public PreparedLabels prepare(String shipmentNo) {
    LabelSetup current = setup.get();
    LabelDataAssembler assembler = new LabelDataAssembler(current.items());
    Shipment shipment = data.shipment(shipmentNo);
    List<FormRegistry.Entry> forms = new ArrayList<>();
    List<List<FormData>> records = new ArrayList<>();
    List<IssuedLabels.IssuedLabel> issued = new ArrayList<>();
    for (LabelContext context : new LabelContext.ShipmentScope(data, shipment).packages()) {
      LabelAssignments.Assignment assignment = current.assignments().resolve(
          shipment.customerCode(), shipment.shipToCode(), context.mainItem().category(), shipment.shippedOn());
      FormRegistry.Entry form = current.forms().find(assignment.form(), assignment.version()).orElseThrow();
      // 続く箱が同じ帳票なら、1つの帳票にまとめる（箱の順は変えない）。
      if (forms.isEmpty() || forms.get(forms.size() - 1) != form) {
        forms.add(form);
        records.add(new ArrayList<>());
      }
      records.get(records.size() - 1).add(assembler.assemble(form.definition(), context));
      issued.add(new IssuedLabels.IssuedLabel(context.shipmentPackage().packageNo(), form.id(), form.version(),
          form.definition().title(), assignment.printer(), assignment.row()));
    }
    List<Group> groups = new ArrayList<>();
    for (int index = 0; index < forms.size(); index++) {
      groups.add(new Group(forms.get(index), List.copyOf(records.get(index))));
    }
    return new PreparedLabels(shipmentNo, List.copyOf(issued), List.copyOf(groups));
  }

  /** 出荷のラベルを作る。すべての箱のラベルを、箱の順に1つの PDF にする（箱ごとに帳票が違ってもよい）。 */
  public IssuedLabels issue(String shipmentNo) {
    PreparedLabels prepared = prepare(shipmentNo);
    List<FormJob> jobs = new ArrayList<>();
    for (Group group : prepared.groups()) {
      jobs.add(FormJob.of(group.form().definition(), group.records()));
    }
    try {
      byte[] pdf = renderer.get().renderAll(jobs, RenderOptions.builder().title("出荷ラベル " + shipmentNo).build());
      return new IssuedLabels(shipmentNo, prepared.labels(), pdf);
    } catch (ValidationException error) {
      // 必須の項目の値がない（マスタの登録漏れなど）。出荷番号を添えて知らせる。
      throw new IllegalStateException("出荷 " + shipmentNo + " のラベルを作れません: " + error.getMessage(), error);
    }
  }

  private static String join(List<LabelSetupCheck.Problem> problems) {
    StringBuilder text = new StringBuilder();
    problems.forEach(problem -> text.append("  ").append(problem).append('\n'));
    return text.toString();
  }
}
