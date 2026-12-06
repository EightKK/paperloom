import type { FormData, Row } from '../definition/form-data.js';
import type { FormDefinition } from '../definition/form-definition.js';
import type { LabelSheetPagination, Pagination } from '../definition/pagination.js';
import { ownValue } from '../values/own-value.js';
import { labelSheetPages } from './label-sheet-pages.js';
import {
  baseScopeOf,
  copyKeyOf,
  copyScopesOf,
  pageWithoutRowsOf,
  sharedScopeOf,
  type BaseScope,
} from './page-scope.js';
import type { RenderPage } from './render-page.js';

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
