import type { FormData } from '../definition/form-data.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { labelPositionOf } from '../definition/geometry.js';
import type { LabelSheetPagination } from '../definition/pagination.js';
import type { CopyScope, RenderScope } from '../values/render-scope.js';
import {
  baseScopeOf,
  copyKeyOf,
  copyScopesOf,
  pageWithoutRowsOf,
  sharedScopeOf,
} from './page-scope.js';
import type { RenderLabel, RenderPage } from './render-page.js';

/**
 * ラベル用紙のページ。1件の印字データを1枚のラベルにし、用紙1枚の面の数ずつページに分ける。
 * $page.number・$page.count は用紙の何枚目か、$record.number は何件目かを表す。
 *
 * @param labelSkip 1枚目の用紙の使用済みの面の数（PaginateOptions.labelSkip）
 * @example labelSheetPages(definition, definition.pagination, records, 3) // 1枚目は4面目から並べる
 */
export function labelSheetPages(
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
    const slotIndex = slot % perSheet;
    const position = labelPositionOf(pagination, slotIndex);
    const key = `${copyKeyOf(copy)}${recordIndex + 1}`;
    sheets[sheetIndex]?.push({ key, scope, slotIndex, ...position });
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
