import { IDENTIFIER_PATTERN } from '../definition/primitives.js';

/**
 * 部品の field に書く参照の文法。
 *
 * | 書き方 | 意味 |
 * |---|---|
 * | `項目名` | 印字データの values の項目（表の列では、その行の項目） |
 * | `$page.number` / `$page.count` | 現在のページ番号 / 総ページ数 |
 * | `$page.isLast` | 最後のページか（true・false） |
 * | `$page.sum.項目名` | このページの行の合計（頁計） |
 * | `$page.carriedSum.項目名` | 前のページまでの行の合計（繰越） |
 * | `$list.一覧名.count` / `$list.一覧名.sum.項目名` | 一覧全体の行数 / 合計 |
 * | `$record.number` / `$record.count` | まとめて印刷するときの何件目か / 全件数 |
 * | `$text.名前` | 帳票定義の texts に置いた文言 |
 * | `$copy.label` / `$copy.id` | 複写式（copies）で、いま描いている部の表示名 / 名前 |
 * | `$copy.number` / `$copy.count` | 複写式で、何部目か / 部数 |
 */

export type FieldReference =
  | { readonly kind: 'value'; readonly key: string }
  | { readonly kind: 'pageNumber' }
  | { readonly kind: 'pageCount' }
  | { readonly kind: 'pageIsLast' }
  | { readonly kind: 'pageSum'; readonly field: string }
  | { readonly kind: 'pageCarriedSum'; readonly field: string }
  | { readonly kind: 'listCount'; readonly list: string }
  | { readonly kind: 'listSum'; readonly list: string; readonly field: string }
  | { readonly kind: 'recordNumber' }
  | { readonly kind: 'recordCount' }
  | { readonly kind: 'text'; readonly name: string }
  | { readonly kind: 'copyLabel' }
  | { readonly kind: 'copyId' }
  | { readonly kind: 'copyNumber' }
  | { readonly kind: 'copyCount' };

/**
 * 参照の文字列を解釈する。文法に合わないときは undefined を返す。
 *
 * @example parseFieldReference('$page.sum.amount') // { kind: 'pageSum', field: 'amount' }
 */
export function parseFieldReference(reference: string): FieldReference | undefined {
  if (!reference.startsWith('$')) {
    return isIdentifier(reference) ? { kind: 'value', key: reference } : undefined;
  }
  const [scope, ...rest] = reference.slice(1).split('.');
  switch (scope) {
    case 'page':
      return parsePageReference(rest);
    case 'list':
      return parseListReference(rest);
    case 'record':
      return parseRecordReference(rest);
    case 'copy':
      return parseCopyReference(rest);
    case 'text':
      return rest.length === 1 && isIdentifier(rest[0])
        ? { kind: 'text', name: rest[0] }
        : undefined;
    default:
      return undefined;
  }
}

/** 参照の中の名前（項目・一覧・文言の名前）か。帳票定義の名前（identifierSchema）と同じ形。 */
function isIdentifier(part: string | undefined): part is string {
  return part !== undefined && IDENTIFIER_PATTERN.test(part);
}

function parsePageReference(parts: readonly string[]): FieldReference | undefined {
  const [name, field] = parts;
  if (parts.length === 1 && name === 'number') return { kind: 'pageNumber' };
  if (parts.length === 1 && name === 'count') return { kind: 'pageCount' };
  if (parts.length === 1 && name === 'isLast') return { kind: 'pageIsLast' };
  if (parts.length !== 2 || !isIdentifier(field)) return undefined;
  if (name === 'sum') return { kind: 'pageSum', field };
  if (name === 'carriedSum') return { kind: 'pageCarriedSum', field };
  return undefined;
}

function parseListReference(parts: readonly string[]): FieldReference | undefined {
  const [list, name, field] = parts;
  if (!isIdentifier(list)) return undefined;
  if (parts.length === 2 && name === 'count') return { kind: 'listCount', list };
  if (parts.length === 3 && name === 'sum' && isIdentifier(field)) {
    return { kind: 'listSum', list, field };
  }
  return undefined;
}

function parseRecordReference(parts: readonly string[]): FieldReference | undefined {
  if (parts.length !== 1) return undefined;
  if (parts[0] === 'number') return { kind: 'recordNumber' };
  if (parts[0] === 'count') return { kind: 'recordCount' };
  return undefined;
}

function parseCopyReference(parts: readonly string[]): FieldReference | undefined {
  if (parts.length !== 1) return undefined;
  switch (parts[0]) {
    case 'label':
      return { kind: 'copyLabel' };
    case 'id':
      return { kind: 'copyId' };
    case 'number':
      return { kind: 'copyNumber' };
    case 'count':
      return { kind: 'copyCount' };
    default:
      return undefined;
  }
}

/** 参照が、複写式（copies）の部ごとに決まる値（$copy.*）かどうか。 */
export function isCopyReference(reference: FieldReference): boolean {
  return (
    reference.kind === 'copyLabel' ||
    reference.kind === 'copyId' ||
    reference.kind === 'copyNumber' ||
    reference.kind === 'copyCount'
  );
}
