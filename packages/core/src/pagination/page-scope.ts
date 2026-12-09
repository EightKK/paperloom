import type { Condition } from '../definition/condition.js';
import type { FormData } from '../definition/form-data.js';
import type { FormDefinition } from '../definition/form-definition.js';
import type { CopyScope, PageScope, RenderScope } from '../values/render-scope.js';
import { createRunningTotals } from '../values/running-totals.js';

/**
 * ページの scope（描画の値の参照先）のうち、ページの分け方によらない部分を作る。
 * 1件ごとにページを作る帳票（paginate.ts）とラベル用紙（label-sheet-pages.ts）の両方が使う。
 */

/** scope のうち、ページによらない部分。 */
export type BaseScope = Omit<RenderScope, 'page'>;

/**
 * どの印字データ・ページでも同じ scope の値。帳票定義だけで決まる値と、合計・繰越の累計（一覧の配列ごとに覚える）。
 * paginate の1回の呼び出しで1回だけ作る。
 */
export type SharedScope = Pick<BaseScope, 'texts' | 'detailWhen' | 'runningTotals'>;

/** どの印字データ・ページでも同じ scope の値を作る。 */
export function sharedScopeOf(definition: FormDefinition): SharedScope {
  return {
    texts: definition.texts ?? {},
    detailWhen: detailConditionsOf(definition),
    runningTotals: createRunningTotals(),
  };
}

/** 1件の印字データ（複写式なら、その1部）を描くときの、ページによらない scope。 */
export function baseScopeOf(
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
    runningTotals: shared.runningTotals,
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
export function copyScopesOf(definition: FormDefinition): (CopyScope | undefined)[] {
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
export function copyKeyOf(copy: CopyScope | undefined): string {
  return copy === undefined ? '' : `c${copy.number}-`;
}

/**
 * 一覧を行で分けないページ（single の1ページ、ラベル用紙の1枚）。$page.number・$page.count だけを持つ。
 * ラベル用紙では、用紙の何枚目か・全部で何枚かを表す。
 */
export function pageWithoutRowsOf(number: number, count: number): PageScope {
  return { number, count, list: undefined, rows: [], firstRowIndex: 0 };
}
