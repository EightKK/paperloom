package dev.paperloom.pdf.trace;

import dev.paperloom.pdf.draw.ComponentPaths;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextFitter;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.trace.TraceEntry.HiddenReason;
import dev.paperloom.pdf.values.Conditions;
import dev.paperloom.pdf.values.RenderScope;
import dev.paperloom.pdf.values.ValueResolver;
import java.util.List;
import java.util.Map;

/**
 * 1ページ（ラベル用紙では1面）を描く間に、描いたものを記録する。部品を描くコードは、部品の枠を {@link #component}・
 * {@link #cell} で知らせてから、文字の大きさなどを {@link #text} などで足す。記録しないとき（{@link #OFF}）は何もしない。
 *
 * <p>描くコードが実際に使った値を受け取り、ここでは描き方を計算し直さない（計算し直すと、描いたものと記録がずれる）。
 */
public final class PageTrace {

  /** 記録しない。 */
  public static final PageTrace OFF = new PageTrace(null, null, null, false);

  private final List<TraceEntry> entries;
  private final TraceEntry.Position position;
  private final RenderScope scope;
  private final boolean includesValues;
  private boolean continued;
  private boolean blockContinued;

  private PageTrace(
      List<TraceEntry> entries, TraceEntry.Position position, RenderScope scope, boolean includesValues) {
    this.entries = entries;
    this.position = position;
    this.scope = scope;
    this.includesValues = includesValues;
  }

  /**
   * @param entries 記録を足す先
   * @param includesValues 印字データの値と、描いた文字を記録するか
   */
  static PageTrace on(
      List<TraceEntry> entries, TraceEntry.Position position, RenderScope scope, boolean includesValues) {
    return new PageTrace(entries, position, scope, includesValues);
  }

  /** これから描くものが、前のページの続きか。 */
  public void continued(boolean value) {
    // OFF はすべての描画で共有するので、書き換えない。
    if (isOn()) {
      continued = value;
    }
  }

  /**
   * これから描くまとまり（row など、途中で分けない部品）が、前のページの続きか。中の表は、見出しと行ごとに
   * {@link #continued} を切り替えるので、まとまり全体の続きは別に持つ。
   */
  public void blockContinued(boolean value) {
    if (isOn()) {
      blockContinued = value;
    }
  }

  /**
   * 部品を描く。
   *
   * @param bounds 部品の枠（回した後）。ページの境で分かれて1つに決まらない部品では null
   */
  public void component(JsonObject component, String path, Rect bounds) {
    if (isOn()) {
      add(path, component.string("type"), component, null, null, sourceOf(component), bounds);
    }
  }

  /** 描かない部品（when を満たさない）と、その中の部品を記録する。 */
  public void hidden(JsonObject component, String path) {
    if (isOn()) {
      hidden(component, path, HiddenReason.CONDITION);
    }
  }

  /** box・stack・row の子のうち、描かないもの（when を満たさない）を記録する。 */
  public void hiddenChildren(JsonObject container, String path) {
    if (!isOn()) {
      return;
    }
    List<JsonObject> children = container.objects("children");
    for (int index = 0; index < children.size(); index++) {
      if (!Conditions.isVisible(children.get(index), scope)) {
        hidden(children.get(index), ComponentPaths.child(path, index), HiddenReason.CONDITION);
      }
    }
  }

  private void hidden(JsonObject component, String path, HiddenReason reason) {
    add(path, component.string("type"), component, null, reason, sourceOf(component), null);
    if (!component.has("children")) {
      return;
    }
    List<JsonObject> children = component.objects("children");
    for (int index = 0; index < children.size(); index++) {
      hidden(children.get(index), ComponentPaths.child(path, index), HiddenReason.PARENT_HIDDEN);
    }
  }

  /** 部品ではないもの（見出しのセル・空の表の文言・下地・透かし・ページ番号）を描く。owner は id と field を持つもの。 */
  public void part(String type, String path, JsonObject owner, Rect bounds) {
    if (isOn()) {
      add(path, type, owner, null, null, sourceOf(owner), bounds);
    }
  }

  /** 部品ではないもの（下地・透かし）を描かない。 */
  public void hiddenPart(String type, String path, JsonObject owner, HiddenReason reason) {
    if (isOn()) {
      add(path, type, owner, null, reason, sourceOf(owner), null);
    }
  }

  /**
   * 表の行のセルを描く。
   *
   * @param rowIndex 一覧の何行目か（0 から。ページで区切らずに数える）
   * @param row 一覧の行の値
   * @param field 行の項目名
   */
  public void cell(JsonObject table, String path, int rowIndex, Map<String, Object> row, String field, Rect bounds) {
    if (isOn()) {
      add(path, "cell", table, rowIndex, null, cellSource(row, field), bounds);
    }
  }

  /** 表のグループの見出しを描く。rowIndex と row は、グループの最初の行。 */
  public void groupHeader(
      JsonObject table, String path, int rowIndex, Map<String, Object> row, String field, Rect bounds) {
    if (isOn()) {
      add(path, "groupHeader", table, rowIndex, null, cellSource(row, field), bounds);
    }
  }

  /** 表の行のセルを描かない。 */
  public void hiddenCell(
      JsonObject table, String path, int rowIndex, Map<String, Object> row, String field, HiddenReason reason) {
    if (isOn()) {
      add(path, "cell", table, rowIndex, reason, cellSource(row, field), null);
    }
  }

  /** 直前に知らせたものに描いた文字と、その大きさ。 */
  public void text(String text, TextBlock block) {
    if (isOn()) {
      TraceEntry last = entries.removeLast();
      entries.add(with(last, valuesWith(last, text), last.boundsMm(), block.style().sizePt(), last.overflowMm()));
    }
  }

  /** 直前に知らせたものの、文字の枠と比べたはみ出し。lengthPx は行の長さ、extentPx は行の並びと比べる枠の長さ。 */
  public void textOverflow(TextBlock block, double lengthPx, double extentPx, boolean isVertical) {
    if (!isOn()) {
      return;
    }
    // 計測の丸めの範囲は、縮める文字の判定（TextFitter.fits）とブラウザの診断と同じく、収まっているとみなす。
    double alongMm = Units.pxToMm(TextFitter.excessPx(block.maxLineWidthPx(), lengthPx));
    double acrossMm = Units.pxToMm(TextFitter.excessPx(block.heightPx(), extentPx));
    overflow(new TraceEntry.Overflow(isVertical ? acrossMm : alongMm, isVertical ? alongMm : acrossMm));
  }

  /**
   * 直前に知らせた、高さを決めない1行の文字の、幅からのはみ出し。収まっているときは書かない（書くと、すべての帳票の
   * 承認済みの記録と違ってしまう）。
   */
  public void textWidthOverflow(TextBlock block, double widthPx) {
    double excessPx = isOn() ? TextFitter.excessPx(block.maxLineWidthPx(), widthPx) : 0;
    if (excessPx > 0) {
      overflow(new TraceEntry.Overflow(Units.pxToMm(excessPx), 0.0));
    }
  }

  /** 直前に知らせた桁枠の文字が、枠からはみ出した長さ。文字の数が枠の数より多いと横にはみ出す。 */
  public void cellsOverflow(double widthPx, TextBlock block, Rect box) {
    if (isOn()) {
      double acrossPx = TextFitter.excessPx(widthPx, Units.mmToPx(box.width()));
      double downPx = TextFitter.excessPx(block.heightPx(), Units.mmToPx(box.height()));
      overflow(new TraceEntry.Overflow(Units.pxToMm(acrossPx), Units.pxToMm(downPx)));
    }
  }

  /** 直前に知らせた row の子が、row の幅からはみ出した長さ（mm）。 */
  public void rowOverflow(double contentWidthMm, double widthMm) {
    if (isOn()) {
      double excessPx = TextFitter.excessPx(Units.mmToPx(contentWidthMm), Units.mmToPx(widthMm));
      overflow(new TraceEntry.Overflow(Units.pxToMm(excessPx), null));
    }
  }

  private void overflow(TraceEntry.Overflow overflow) {
    TraceEntry last = entries.removeLast();
    entries.add(with(last, last.values(), last.boundsMm(), last.fontPt(), overflow));
  }

  /** 直前に知らせたものの、バーコードにした値。 */
  public void encodedValue(String value) {
    if (isOn()) {
      TraceEntry last = entries.removeLast();
      entries.add(with(last, valuesWith(last, value), last.boundsMm(), last.fontPt(), last.overflowMm()));
    }
  }

  /** 直前に知らせたものを、描かなかったことにする（描けない値と画像、空の画像）。 */
  public void notDrawn(HiddenReason reason) {
    if (!isOn()) {
      return;
    }
    TraceEntry last = entries.removeLast();
    entries.add(
        new TraceEntry(
            last.path(), last.type(), last.componentId(), last.position(), last.rowIndex(), last.continued(), reason,
            last.sourceField(), valuesWith(last, null), null, null, null));
  }

  private boolean isOn() {
    return entries != null;
  }

  /** 値の参照元。field がなければ null。 */
  private record Source(String field, Object value) {

    private static final Source NONE = new Source(null, null);
  }

  private Source sourceOf(JsonObject component) {
    if (!component.has("field")) {
      return Source.NONE;
    }
    String field = component.string("field");
    return new Source(field, includesValues ? ValueResolver.resolve(field, scope) : null);
  }

  private Source cellSource(Map<String, Object> row, String field) {
    return new Source(field, includesValues ? ValueResolver.rowValue(row, field) : null);
  }

  private void add(
      String path, String type, JsonObject owner, Integer rowIndex, HiddenReason reason, Source source, Rect bounds) {
    TraceEntry.Values values = includesValues ? new TraceEntry.Values(source.value(), null) : null;
    entries.add(
        new TraceEntry(
            path, type, owner.string("id", null), position, rowIndex, continued || blockContinued, reason,
            source.field(), values, bounds, null, null));
  }

  private TraceEntry.Values valuesWith(TraceEntry entry, String displayText) {
    return includesValues ? new TraceEntry.Values(entry.values().value(), displayText) : null;
  }

  private static TraceEntry with(
      TraceEntry entry, TraceEntry.Values values, Rect bounds, Double fontPt, TraceEntry.Overflow overflow) {
    return new TraceEntry(
        entry.path(), entry.type(), entry.componentId(), entry.position(), entry.rowIndex(), entry.continued(),
        entry.hiddenReason(), entry.sourceField(), values, bounds, fontPt, overflow);
  }
}
