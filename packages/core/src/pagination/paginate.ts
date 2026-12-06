import type { Condition } from '../definition/condition.js';
import type { FormData, Row } from '../definition/form-data.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { labelPositionOf, type PositionMm } from '../definition/geometry.js';
import type { LabelSheetPagination, Pagination } from '../definition/pagination.js';
import type { CopyScope, PageScope, RenderScope } from '../values/render-scope.js';
import { ownValue } from '../values/own-value.js';

/**
 * 描画する1ページ分の情報。flow の帳票では、1件の印字データ全体が1つの RenderPage になり、
 * 実際の改ページはブラウザが行う（ADR 0001）。
 */
export interface RenderPage {
  /** 描画側の key に使う、ページを一意に表す文字列。 */
  readonly key: string;
  readonly scope: RenderScope;
  /** labelSheet の帳票で、このページ（用紙1枚）に並べるラベル。それ以外の帳票では undefined。 */
  readonly labels?: readonly RenderLabel[];
}

/** ラベル用紙に並べる1枚のラベル。位置は描ける領域の左上からの距離。 */
export interface RenderLabel extends PositionMm {
  readonly key: string;
  readonly scope: RenderScope;
}

export interface PaginateOptions {
  /**
   * labelSheet の帳票で、1枚目の用紙の使用済みの面の数。その面を飛ばして並べる。小数は切り捨て、
   * 面の数以上は「面の数 - 1」、負の数と有限の数でない値は 0 として扱う。
   */
  readonly labelSkip?: number;
}

/**
 * 印字データの一覧から、描画するページの一覧を作る。
 * 印字データは検証済み（validateRecords を通したもの）を渡す。
 *
 * @example
 * const pages = paginate(definition, [data1, data2]);
 * // fixedRows の帳票なら、データごとに一覧を rowsPerPage 行ずつに分けたページが並ぶ
 */
export function paginate(
  definition: FormDefinition,
  records: readonly FormData[],
  options: PaginateOptions = {},
): RenderPage[] {
  const { pagination } = definition;
  if (pagination.mode === 'labelSheet') {
    return labelSheetPages(definition, pagination, records, options.labelSkip ?? 0);
  }
  const shared = sharedScopeOf(definition);
  const copies = copyScopesOf(definition);
  return records.flatMap((data, index) =>
    copies.flatMap((copy) => {
      const record = { number: index + 1, count: records.length };
      return paginateRecord(pagination, baseScopeOf(shared, data, record, copy), copyKeyOf(copy));
    }),
  );
}

/** ページの分け方のうち、1件の印字データごとにページを作るもの。labelSheet は labelSheetPages で用紙に並べる。 */
type RecordPagination = Exclude<Pagination, LabelSheetPagination>;

type BaseScope = Omit<RenderScope, 'page'>;

/** 帳票定義だけで決まり、どの印字データ・ページでも同じ scope の値。帳票ごとに1回だけ作る。 */
type SharedScope = Pick<BaseScope, 'texts' | 'detailWhen'>;

function sharedScopeOf(definition: FormDefinition): SharedScope {
  return { texts: definition.texts ?? {}, detailWhen: detailConditionsOf(definition) };
}

/** 1件の印字データ（複写式なら、その1部）を描くときの、ページによらない scope。 */
function baseScopeOf(
  shared: SharedScope,
  data: FormData,
  record: RenderScope['record'],
  copy: CopyScope | undefined,
): BaseScope {
  return {
    values: data.values ?? {},
    lists: data.lists ?? {},
    texts: shared.texts,
    record,
    copy,
    detailWhen: shared.detailWhen,
  };
}

/** 一覧ごとの明細の行の条件（inputs.lists の detailWhen）。条件のない一覧は含めない。 */
function detailConditionsOf(definition: FormDefinition): Record<string, Condition> {
  return Object.fromEntries(
    Object.entries(definition.inputs.lists ?? {}).flatMap(([name, spec]) =>
      spec.detailWhen === undefined ? [] : [[name, spec.detailWhen]],
    ),
  );
}

/**
 * 複写式（copies）の部の一覧。copies がない帳票では、部の区別がない1部（undefined）だけを返す。
 * 1件の印字データを部の数だけ続けて描く（1件目の全部、2件目の全部、…の順）。
 */
function copyScopesOf(definition: FormDefinition): (CopyScope | undefined)[] {
  const { copies } = definition;
  if (copies === undefined) {
    return [undefined];
  }
  return copies.map((copy, index) => ({
    id: copy.id,
    label: copy.label,
    number: index + 1,
    count: copies.length,
  }));
}

/** ページの key に付ける、部を区別する文字列。copies がない帳票では空。 */
function copyKeyOf(copy: CopyScope | undefined): string {
  return copy === undefined ? '' : `c${copy.number}-`;
}

function paginateRecord(
  pagination: RecordPagination,
  base: BaseScope,
  prefix: string,
): RenderPage[] {
  switch (pagination.mode) {
    case 'flow':
      return [{ key: `${prefix}${base.record.number}`, scope: { ...base, page: undefined } }];
    case 'single':
      return [singlePage(base, prefix)];
    case 'fixedRows':
      return fixedRowsPages(base, pagination.list, pagination.rowsPerPage, prefix);
  }
}

/**
 * ラベル用紙のページ。1件の印字データを1枚のラベルにし、用紙1枚の面の数ずつページに分ける。
 * $page.number・$page.count は用紙の何枚目か、$record.number は何件目かを表す。
 */
function labelSheetPages(
  definition: FormDefinition,
  pagination: LabelSheetPagination,
  records: readonly FormData[],
  labelSkip: number,
): RenderPage[] {
  const perSheet = pagination.columns * pagination.rows;
  const skip = labelSkipOf(labelSkip, perSheet);
  const entries = labelEntriesOf(definition, records);
  const shared = sharedScopeOf(definition);
  const sheetCount = Math.ceil((entries.length + skip) / perSheet);
  // 置くときに用紙ごとに振り分ける。用紙ごとに全件をたどると、件数×枚数の手間になり、数千件で遅くなる。
  const sheets: RenderLabel[][] = Array.from({ length: sheetCount }, () => []);
  entries.forEach(({ data, recordIndex, copy }, entryIndex) => {
    const slot = entryIndex + skip;
    const sheetIndex = Math.floor(slot / perSheet);
    const record = { number: recordIndex + 1, count: records.length };
    const scope: RenderScope = {
      ...baseScopeOf(shared, data, record, copy),
      page: pageWithoutRowsOf(sheetIndex + 1, sheetCount),
    };
    const position = labelPositionOf(pagination, slot % perSheet);
    sheets[sheetIndex]?.push({ key: `${copyKeyOf(copy)}${recordIndex + 1}`, scope, ...position });
  });
  return sheets.flatMap((labels, sheetIndex) => {
    const [first] = labels;
    // ページ全体の scope は描画に使わないが、型をそろえるため最初のラベルのものにする。
    return first === undefined
      ? []
      : [{ key: `sheet-${sheetIndex + 1}`, scope: first.scope, labels }];
  });
}

/**
 * 1枚目の用紙で飛ばす面の数（0〜面の数 - 1）。画面の入力欄から来る値は NaN などのこともあり、そのまま
 * 使うと面の位置が計算できず、1ページも作らない。有限の数でなければ飛ばさない（0）。
 */
function labelSkipOf(labelSkip: number, perSheet: number): number {
  if (!Number.isFinite(labelSkip)) {
    return 0;
  }
  return Math.min(Math.max(Math.trunc(labelSkip), 0), perSheet - 1);
}

/**
 * 一覧を行で分けないページ（single の1ページ、ラベル用紙の1枚）。$page.number・$page.count だけを持つ。
 * ラベル用紙では、用紙の何枚目か・全部で何枚かを表す。
 */
function pageWithoutRowsOf(number: number, count: number): PageScope {
  return { number, count, list: undefined, rows: [], firstRowIndex: 0 };
}

/** ラベル1面ずつに描く印字データ。複写式なら、1件を部の数だけ続けて並べる。 */
function labelEntriesOf(
  definition: FormDefinition,
  records: readonly FormData[],
): { data: FormData; recordIndex: number; copy: CopyScope | undefined }[] {
  const copies = copyScopesOf(definition);
  return records.flatMap((data, recordIndex) =>
    copies.map((copy) => ({ data, recordIndex, copy })),
  );
}

function singlePage(base: BaseScope, prefix: string): RenderPage {
  return {
    key: `${prefix}${base.record.number}-1`,
    scope: { ...base, page: pageWithoutRowsOf(1, 1) },
  };
}

function fixedRowsPages(
  base: BaseScope,
  list: string,
  rowsPerPage: number,
  prefix: string,
): RenderPage[] {
  const pages = splitIntoPages(ownValue(base.lists, list) ?? [], rowsPerPage);
  return pages.map((rows, pageIndex) => ({
    key: `${prefix}${base.record.number}-${pageIndex + 1}`,
    scope: {
      ...base,
      page: {
        number: pageIndex + 1,
        count: pages.length,
        list,
        rows,
        firstRowIndex: pageIndex * rowsPerPage,
      },
    },
  }));
}

/** 行を決まった数ずつに分ける。行が0件でも、様式を印刷できるように空のページを1つ返す。 */
export function splitIntoPages(rows: readonly Row[], rowsPerPage: number): Row[][] {
  if (rows.length === 0) {
    return [[]];
  }
  const pages: Row[][] = [];
  for (let start = 0; start < rows.length; start += rowsPerPage) {
    pages.push(rows.slice(start, start + rowsPerPage));
  }
  return pages;
}
