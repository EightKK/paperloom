import {
  paginate,
  type FormData,
  type FormDefinition,
  type RenderTrace,
  type TraceEntry,
  type TraceOverflow,
} from '@paperloom/core';
import { collectRenderTrace } from '@paperloom/vue';
import { CSS_PX_PER_MM } from './css-pixels.js';
import { describeCell, parseCellKey } from './describe-cell.js';
import { describeComponent, type ComponentSummary } from './describe-component.js';
import {
  areaPositionsOf,
  breakReasonLabelOf,
  positionKeyOf,
  positionLabelOf,
  type AreaPosition,
  type ItemPosition,
} from './item-position.js';
import { NO_TEXT, textInfoOf, type TextInfo } from './measure-text.js';
import type { TextCapacity } from './text-capacity.js';
import { VUE_DOM } from './vue-dom.js';

/**
 * 描画した帳票の要素（data-pl-path の付いた部品と、data-pl-cell の付いた表のセル）を測り、画面に重ねる枠の情報を
 * 作る。位置は描画結果から取るので、stack・row で流し込んだ部品や回した部品でも実際の場所に重なる。
 * 実際の文字の大きさとはみ出し量は、描画の検査（form-test）と食い違わないよう、描画の記録から取る。
 */

export interface PixelBox {
  readonly x: number;
  readonly y: number;
  readonly width: number;
  readonly height: number;
}

export interface OverlayItem {
  /** 描いた部品1つを表す名前（item-position.ts の positionKeyOf）。 */
  readonly key: string;
  readonly path: string;
  readonly summary: ComponentSummary;
  readonly position: ItemPosition;
  /** 帳票（.pl-document）の左上からの枠の位置と大きさ（等倍の px）。 */
  readonly box: PixelBox;
  /** 用紙の左上からの枠の位置と大きさ（mm）。 */
  readonly boxMm: PixelBox;
  /** 帳票の左上からの、描いた文字の範囲（等倍の px）。文字を描いていなければ undefined。 */
  readonly textBox: PixelBox | undefined;
  /** 用紙の左上からの、描いた文字の範囲（mm）。 */
  readonly textBoxMm: PixelBox | undefined;
  /** 実際に描いた文字の大きさ（pt。縮めた後）。文字でないか、測れなければ undefined。 */
  readonly drawnFontPt: number | undefined;
  /** 枠からはみ出した長さ（mm）。収まっていれば undefined。 */
  readonly overflowMm: TraceOverflow | undefined;
  /** 書式を当てる前の、差し込んだ値。差し込む値のない部品では undefined。 */
  readonly value: TraceEntry['value'];
  /** 表示している文字。文字を描かない部品では undefined。 */
  readonly text: string | undefined;
  /** 入る文字数の目安（指定した文字の大きさで）。 */
  readonly capacity: TextCapacity | undefined;
  /** shrink で下限まで縮めたときに入る文字数の目安。 */
  readonly shrinkCapacity: TextCapacity | undefined;
  /** 表の列ごとの、1つのセルに入る文字数の目安。 */
  readonly columnCapacities: readonly (TextCapacity | undefined)[];
}

/** 描いた用紙1枚。 */
export interface SheetInfo {
  readonly sheetNumber: number;
  readonly box: PixelBox;
  /** 何ページ目の、どの件・部か。 */
  readonly label: string;
  /** 前のページから分かれた理由。最初のページと、改ページが印刷のときに決まる帳票では undefined。 */
  readonly breakReason: string | undefined;
}

export interface MeasuredDocument {
  readonly items: readonly OverlayItem[];
  readonly sheets: readonly SheetInfo[];
}

/** 描いた帳票。PaperloomDocument に渡したものと同じ値にする。 */
export interface DrawnDocument {
  readonly definition: FormDefinition;
  readonly records: readonly FormData[];
  readonly labelSkip: number;
}

/**
 * 帳票の要素を測る。
 * @param root PaperloomDocument の要素（.pl-document）
 * @param scale 画面での拡大率。測った位置を等倍に戻すのに使う
 * @returns 渡した帳票をまだ描いていなければ undefined（印字データを選び直した直後。描き終わると測り直す）
 */
export function measureDocument(
  root: HTMLElement,
  drawn: DrawnDocument,
  scale: number,
): MeasuredDocument | undefined {
  const { definition, records, labelSkip } = drawn;
  const sheets = Array.from(root.querySelectorAll(VUE_DOM.sheet));
  const pages = paginate(definition, records, { labelSkip });
  if (sheets.length !== pages.length) return undefined;
  const isPaged = definition.pagination.mode !== 'flow';
  const areas = areaPositionsOf(sheets, pages, isPaged);
  const trace = collectRenderTrace(root, { ...drawn, includeValues: true });
  const context: MeasureContext = {
    definition,
    areas,
    entries: entriesByKey(trace),
    rootRect: root.getBoundingClientRect(),
    scale,
  };
  const elements = Array.from(
    root.querySelectorAll<HTMLElement>(
      `[${VUE_DOM.pathAttribute}]:not([${VUE_DOM.cellAttribute}])`,
    ),
  );
  return {
    items: elements.flatMap((element) => itemsOf(context, element)),
    sheets: sheetInfosOf(sheets, context, trace),
  };
}

interface MeasureContext {
  readonly definition: FormDefinition;
  readonly areas: ReadonlyMap<Element, AreaPosition>;
  /** 描画の記録。描いた部品の名前（positionKeyOf）で引く。 */
  readonly entries: ReadonlyMap<string, TraceEntry>;
  readonly rootRect: DOMRect;
  readonly scale: number;
}

function entriesByKey(trace: RenderTrace): Map<string, TraceEntry> {
  return new Map(
    trace.entries.map((entry) => [
      positionKeyOf(entry.path, {
        page: entry.page,
        recordNumber: entry.recordIndex + 1,
        copy: entry.copyId === undefined ? undefined : { id: entry.copyId, label: '' },
        slotIndex: entry.slotIndex,
        rowIndex: entry.rowIndex,
      }),
      entry,
    ]),
  );
}

/** 部品の要素1つから作る枠。表は、表の枠に続けてセルの枠も作る。 */
function itemsOf(context: MeasureContext, element: HTMLElement): OverlayItem[] {
  const path = element.getAttribute(VUE_DOM.pathAttribute) ?? '';
  const summary = describeComponent(context.definition, path);
  const area = context.areas.get(
    element.closest(VUE_DOM.label) ?? element.closest(VUE_DOM.sheet) ?? element,
  );
  if (summary === undefined || area === undefined) return [];
  const item = itemOf(context, element, summary, area.position, textInfoOf(element, summary));
  const cells = Array.from(element.querySelectorAll<HTMLElement>(`[${VUE_DOM.cellAttribute}]`));
  return [item, ...cells.flatMap((cell) => cellItemOf(context, cell, item, area))];
}

function cellItemOf(
  context: MeasureContext,
  element: HTMLElement,
  table: OverlayItem,
  { position, firstRowIndex }: AreaPosition,
): OverlayItem[] {
  const address = parseCellKey(element.getAttribute(VUE_DOM.cellAttribute) ?? '');
  if (address === undefined) return [];
  const summary = describeCell(context.definition, table.path, address);
  if (summary === undefined) return [];
  const { rowOnPage, columnIndex, isLower } = address;
  const rowIndex = rowOnPage === undefined ? undefined : firstRowIndex + rowOnPage;
  const hasCapacity = rowOnPage !== undefined && !isLower;
  const text = {
    ...NO_TEXT,
    text: element.textContent.trim() || undefined,
    capacity: hasCapacity ? table.columnCapacities[columnIndex] : undefined,
  };
  return [itemOf(context, element, summary, { ...position, rowIndex }, text)];
}

function itemOf(
  { entries, rootRect, scale }: MeasureContext,
  element: HTMLElement,
  summary: ComponentSummary,
  position: ItemPosition,
  text: TextInfo,
): OverlayItem {
  const key = positionKeyOf(summary.path, position);
  const entry = entries.get(key);
  const sheetRect = element.closest(VUE_DOM.sheet)?.getBoundingClientRect() ?? rootRect;
  const rect = element.getBoundingClientRect();
  const textRect = textRectOf(element, text);
  const { overflowMm } = entry ?? {};
  const isOverflowing =
    overflowMm != null && (overflowMm.width > 0 || (overflowMm.height ?? 0) > 0);
  return {
    key,
    path: summary.path,
    summary,
    position,
    box: relativeBox(rect, rootRect, scale, 1),
    boxMm: relativeBox(rect, sheetRect, scale, CSS_PX_PER_MM),
    textBox: textRect && relativeBox(textRect, rootRect, scale, 1),
    textBoxMm: textRect && relativeBox(textRect, sheetRect, scale, CSS_PX_PER_MM),
    drawnFontPt: entry?.fontPt ?? undefined,
    overflowMm: isOverflowing ? overflowMm : undefined,
    value: entry?.value,
    ...text,
  };
}

/**
 * 描いた文字の範囲。文字を入れる要素は枠いっぱいに広がっていることがあるので、要素ではなく、最初の文字から
 * 最後の文字までを測る。
 */
function textRectOf(element: HTMLElement, { text }: TextInfo): DOMRect | undefined {
  if (text === undefined || text === '') return undefined;
  const { ownerDocument: document } = element;
  const content = element.querySelector(VUE_DOM.textContent) ?? element;
  const walker = document.createTreeWalker(content, NodeFilter.SHOW_TEXT);
  const range = document.createRange();
  const first = walker.nextNode();
  if (first === null) return undefined;
  range.setStart(first, 0);
  for (let node: Node | null = first; node !== null; node = walker.nextNode()) {
    range.setEnd(node, node.textContent?.length ?? 0);
  }
  return range.getBoundingClientRect();
}

function relativeBox(rect: DOMRect, origin: DOMRect, scale: number, unitPx: number): PixelBox {
  const factor = scale * unitPx;
  return {
    x: (rect.left - origin.left) / factor,
    y: (rect.top - origin.top) / factor,
    width: rect.width / factor,
    height: rect.height / factor,
  };
}

function sheetInfosOf(
  sheets: readonly Element[],
  { areas, rootRect, scale }: MeasureContext,
  trace: RenderTrace,
): SheetInfo[] {
  return sheets.flatMap((sheet): SheetInfo[] => {
    const position = areas.get(sheet)?.position;
    if (position === undefined) return [];
    const pageBreak = trace.pageBreaks?.find(({ page }) => page === position.page);
    return [
      {
        sheetNumber: position.sheetNumber,
        box: relativeBox(sheet.getBoundingClientRect(), rootRect, scale, 1),
        label: positionLabelOf(position),
        breakReason: pageBreak && breakReasonLabelOf(pageBreak.reason),
      },
    ];
  });
}
