import {
  DEFAULTS,
  paginate,
  RENDER_TRACE_VERSION,
  evaluateCondition,
  type FormData,
  type FormDefinition,
  type RenderPage,
  type RenderScope,
  type RenderTrace,
  type TraceEntry,
  type TracePageBreak,
} from '@paperloom/core';
import { BODY_PATH } from '../layout/flow-break.js';
import {
  displayTextOf,
  hasRenderError,
  hiddenEntry,
  shownEntry,
  sourceOf,
  type TraceArea,
  type TracePosition,
} from './trace-area.js';
import { traceComponent } from './trace-components.js';
import { createTraceMeasure } from './trace-measure.js';

const BACKGROUND_PATH = '/background';
const WATERMARK_PATH = '/watermark';
const PAGE_NUMBER_PATH = '/pagination/pageNumber';

/** 記録する帳票。PaperloomDocument に渡したものと同じ値を渡す。 */
export interface RenderTraceInput {
  readonly definition: FormDefinition;
  readonly records: readonly FormData[];
  readonly labelSkip?: number | undefined;
  /**
   * 印字データの値と、描いた文字を記録するか。省略すると記録しない。得意先名や金額などの実データが
   * ログに残らないよう、試験用のデータで描いたときだけ true にする。
   */
  readonly includeValues?: boolean | undefined;
}

/**
 * 描画した帳票から、どこに何を描いたかの記録（schema/render-trace.schema.json）を作る。Java の
 * RenderOptions.onRenderTrace と同じ形。PaperloomDocument の rendered の後に呼ぶ。呼ばなければ何も記録しない。
 *
 * flow の帳票は、改ページを印刷のときに Chrome が決めるので、ページと位置は測れない（null）。
 *
 * @param root PaperloomDocument を描いた要素か、それを含む要素。帳票を1つだけ含むこと
 * @throws {Error} 渡した帳票が描かれていないとき（別の帳票の記録と取り違えないため）
 *
 * @example
 * const trace = collectRenderTrace(element, { definition, records, includeValues: true });
 * trace.entries.filter((entry) => entry.componentId === 'grandTotal');
 */
export function collectRenderTrace(root: HTMLElement, input: RenderTraceInput): RenderTrace {
  const { definition, records } = input;
  const pages = paginate(definition, records, { labelSkip: input.labelSkip ?? 0 });
  const sheets = Array.from(root.querySelectorAll<HTMLElement>('.pl-sheet'));
  if (sheets.length !== pages.length) {
    throw new Error(
      `描画した用紙（${sheets.length}）と、渡した帳票から決まる用紙（${pages.length}）の数が違います。` +
        '描画が終わってから、PaperloomDocument と同じ帳票定義・印字データ・labelSkip を渡してください',
    );
  }
  const isPaged = definition.pagination.mode !== 'flow';
  const entries = pages.flatMap((page, index) => {
    const sheet = sheets[index];
    return sheet === undefined ? [] : traceSheet(input, page, sheet, isPaged ? index + 1 : null);
  });
  return {
    traceVersion: RENDER_TRACE_VERSION,
    renderer: 'browser',
    formId: definition.id,
    formVersion: definition.version,
    jobIndex: 0,
    includesValues: input.includeValues === true,
    pageCount: isPaged ? pages.length : null,
    pageBreaks: isPaged ? pageBreaksOf(pages) : null,
    entries: [...entries, ...pageNumberEntries(input, pages[0])],
  };
}

function traceSheet(
  input: RenderTraceInput,
  page: RenderPage,
  sheet: HTMLElement,
  pageNumber: number | null,
): TraceEntry[] {
  const { definition } = input;
  const measure = createTraceMeasure(sheet, pageNumber !== null);
  const areaOf = (element: Element, scope: RenderScope, slotIndex?: number): TraceArea => ({
    scope,
    formats: definition.formats ?? {},
    elements: elementsByPath(element),
    measure,
    includesValues: input.includeValues === true,
    position: positionOf(scope, pageNumber, slotIndex),
  });
  const labels = Array.from(sheet.querySelectorAll('.pl-label'));
  const areas =
    page.labels === undefined
      ? [{ element: sheet as Element, area: areaOf(sheet, page.scope) }]
      : page.labels.flatMap((label, index) => {
          const element = labels[index];
          if (element === undefined) return [];
          return [{ element, area: areaOf(element, label.scope, label.slotIndex) }];
        });
  return [
    ...backgroundEntries(definition, areaOf(sheet, page.scope)),
    ...areas.flatMap(({ element, area }) => [
      ...traceComponent(area, definition.body, BODY_PATH),
      ...watermarkEntries(definition, area, element),
    ]),
  ];
}

function positionOf(
  scope: RenderScope,
  page: number | null,
  slotIndex: number | undefined,
): TracePosition {
  return {
    page,
    recordIndex: scope.record.number - 1,
    ...(scope.copy === undefined ? {} : { copyId: scope.copy.id }),
    ...(slotIndex === undefined ? {} : { slotIndex }),
  };
}

function elementsByPath(root: Element): Map<string, Element> {
  return new Map(
    Array.from(root.querySelectorAll('[data-pl-path]'), (element) => [
      element.getAttribute('data-pl-path') ?? '',
      element,
    ]),
  );
}

function backgroundEntries(definition: FormDefinition, area: TraceArea): TraceEntry[] {
  const { background } = definition;
  const element = area.elements.get(BACKGROUND_PATH);
  if (background === undefined || element === undefined) return [];
  if (!(background.print ?? DEFAULTS.backgroundPrint)) {
    return [hiddenEntry(area, BACKGROUND_PATH, 'background', 'notPrinted')];
  }
  if (hasRenderError(element)) {
    return [hiddenEntry(area, BACKGROUND_PATH, 'background', 'renderError')];
  }
  const boundsMm = area.measure.boundsOf(element);
  return [shownEntry(area, BACKGROUND_PATH, 'background', { boundsMm })];
}

function watermarkEntries(
  definition: FormDefinition,
  area: TraceArea,
  root: Element,
): TraceEntry[] {
  const { watermark } = definition;
  if (watermark === undefined) return [];
  const source = sourceOf(area, watermark.field);
  const text = root.querySelector('.pl-watermark__text');
  if (text === null) {
    const isExcluded =
      watermark.when !== undefined && !evaluateCondition(watermark.when, area.scope);
    const reason = isExcluded ? 'condition' : 'emptyValue';
    return [hiddenEntry(area, WATERMARK_PATH, 'watermark', reason, source)];
  }
  return [
    shownEntry(area, WATERMARK_PATH, 'watermark', {
      ...source,
      ...displayTextOf(area, text.textContent),
      boundsMm: area.measure.boundsOf(text),
      fontPt: area.measure.fontPtOf(text),
    }),
  ];
}

/** flow の帳票のページ番号。@page の CSS が印刷のときに描くので、あることだけが分かる。最初の件（部）に1つ記録する。 */
function pageNumberEntries(
  { definition, includeValues }: RenderTraceInput,
  firstPage: RenderPage | undefined,
): TraceEntry[] {
  const { pagination } = definition;
  if (pagination.mode !== 'flow' || pagination.pageNumber === undefined) return [];
  if (firstPage === undefined) return [];
  return [
    {
      path: PAGE_NUMBER_PATH,
      type: 'pageNumber',
      ...positionOf(firstPage.scope, null, undefined),
      visible: true,
      ...(includeValues === true ? { displayText: null } : {}),
      boundsMm: null,
      fontPt: null,
    },
  ];
}

/** ページの大きさが決まる帳票の、2ページ目からの改ページの理由。 */
function pageBreaksOf(pages: readonly RenderPage[]): TracePageBreak[] {
  return pages.slice(1).map((page, index) => {
    const previous = pages[index] ?? page;
    const { page: pageNumber, ...position } = positionOf(page.scope, index + 2, undefined);
    return { page: pageNumber ?? index + 2, ...position, reason: breakReasonOf(previous, page) };
  });
}

function breakReasonOf(previous: RenderPage, page: RenderPage): TracePageBreak['reason'] {
  if (page.labels !== undefined) return 'sheetFull';
  if (previous.scope.record.number !== page.scope.record.number) return 'record';
  return previous.scope.copy?.id === page.scope.copy?.id ? 'rowsPerPage' : 'copy';
}
