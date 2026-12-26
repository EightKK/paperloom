package dev.paperloom.pdf.trace;

import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.values.RenderScope;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 帳票を描く間の記録を集め、帳票1つを描き終えるたびに利用側の関数へ渡す。1つの PDF を作る間だけ使う。
 * 記録しないとき（{@link #OFF}）は何も集めない（大量の件数を描くときのメモリーと時間を増やさない）。
 */
public final class TraceRecorder {

  /** 記録しない。 */
  public static final TraceRecorder OFF = new TraceRecorder(null, false, 0);

  private final Consumer<RenderTrace> listener;
  private final boolean includesValues;
  private final int recordOffset;
  private List<TraceEntry> entries = new ArrayList<>();
  private List<TracePageBreak> pageBreaks = new ArrayList<>();

  private TraceRecorder(Consumer<RenderTrace> listener, boolean includesValues, int recordOffset) {
    this.listener = listener;
    this.includesValues = includesValues;
    this.recordOffset = recordOffset;
  }

  /**
   * @param listener 記録を受け取る関数。null なら記録しない
   * @param includesValues 印字データの値と、描いた文字を記録するか
   * @param recordOffset 描く印字データの最初の件が、利用側が渡した一覧の何件目か（renderEach で分けた PDF の最初の件）
   */
  public static TraceRecorder of(Consumer<RenderTrace> listener, boolean includesValues, int recordOffset) {
    return listener == null ? OFF : new TraceRecorder(listener, includesValues, recordOffset);
  }

  /** @param slotIndex ラベル用紙の何番目の面か（0 から）。ラベル用紙の面でなければ null */
  public PageTrace page(RenderScope scope, int pageNumber, Integer slotIndex) {
    if (listener == null) {
      return PageTrace.OFF;
    }
    TraceEntry.Position position =
        new TraceEntry.Position(pageNumber, recordIndexOf(scope), copyIdOf(scope), slotIndex);
    return PageTrace.on(entries, position, scope, includesValues);
  }

  /** 件・部・行の数・ラベル用紙の面で決まる改ページを記録する。 */
  public void pageBreak(RenderScope scope, int pageNumber, TracePageBreak.Reason reason) {
    pageBreak(scope, pageNumber, reason, null, null, List.of());
  }

  /** 改ページを記録する。path と rowIndex は、当てはまらなければ null。relaxedRules は、守れなかった指定。 */
  public void pageBreak(
      RenderScope scope,
      int pageNumber,
      TracePageBreak.Reason reason,
      String path,
      Integer rowIndex,
      List<String> relaxedRules) {
    if (listener != null) {
      pageBreaks.add(
          new TracePageBreak(pageNumber, recordIndexOf(scope), copyIdOf(scope), reason, path, rowIndex, relaxedRules));
    }
  }

  /** 帳票1つを描き終えた。集めた記録を渡し、次の帳票に備える。 */
  public void finishJob(FormDefinition definition, int jobIndex, int pageCount) {
    if (listener == null) {
      return;
    }
    RenderTrace trace =
        new RenderTrace(
            definition.id(), definition.version(), jobIndex, includesValues, pageCount, List.copyOf(pageBreaks),
            List.copyOf(entries));
    entries = new ArrayList<>();
    pageBreaks = new ArrayList<>();
    listener.accept(trace);
  }

  private int recordIndexOf(RenderScope scope) {
    return recordOffset + scope.record().number() - 1;
  }

  private static String copyIdOf(RenderScope scope) {
    return scope.copy() == null ? null : scope.copy().id();
  }
}
