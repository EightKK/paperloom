import { directoryOf } from '../validation/parts/expand-parts.js';
import type { ResolvedPart } from '../validation/parts/part-sources.js';

/** 帳票定義1つと、組み込んだ共通部品（resolveDefinition の結果の parts）。 */
export interface FormWithParts<Form> {
  /** 使用先の一覧に出す、帳票の情報。 */
  readonly form: Form;
  /** 帳票定義のファイル。どの帳票でも同じ起点からの相対パス（/ 区切り）。 */
  readonly file: string;
  readonly parts: readonly ResolvedPart[];
}

/** 共通部品を使う場所。 */
export type PartPlace = Pick<ResolvedPart, 'id' | 'path' | 'parentId'>;

/** 共通部品の1つの版と、それを使う帳票。 */
export interface PartUsage<Form> {
  readonly id: string;
  readonly version: number;
  readonly title: string;
  /** 共通部品のファイル。帳票定義のファイルと同じ起点からの相対パス。 */
  readonly file: string;
  readonly forms: readonly { readonly form: Form; readonly places: readonly PartPlace[] }[];
}

/**
 * 共通部品のファイルごとに、使っている帳票と場所をまとめる。共通部品を直す前に、影響する帳票を確かめるために使う。
 * 別の共通部品の中で使っている帳票も含む。共通部品の id・版・ファイルの順に並べ、帳票は渡した順のままにする。
 *
 * @example
 * listPartUsages([{ form: 'deliveryNote', file: 'definitions/delivery-note-v1.json', parts }])
 * // [{ id: 'address', version: 1, file: 'definitions/parts/address-v1.json',
 * //    forms: [{ form: 'deliveryNote', places: [{ id: 'shipTo', path: '/body/children/0' }] }], … }]
 */
export function listPartUsages<Form>(forms: readonly FormWithParts<Form>[]): PartUsage<Form>[] {
  const usages = new Map<
    string,
    PartUsage<Form> & { forms: { form: Form; places: PartPlace[] }[] }
  >();
  for (const { form, file: formFile, parts } of forms) {
    for (const file of new Set(parts.map((part) => part.file))) {
      const used = parts.filter((part) => part.file === file);
      const [first] = used;
      if (first === undefined) continue;
      const path = joinPath(directoryOf(formFile), file);
      const { partId: id, version, title } = first;
      const usage = usages.get(path) ?? { id, version, title, file: path, forms: [] };
      usage.forms.push({ form, places: used.map(placeOf) });
      usages.set(path, usage);
    }
  }
  return [...usages.values()].sort(compareUsages);
}

function placeOf({ id, path, parentId }: ResolvedPart): PartPlace {
  return { id, path, ...(parentId === undefined ? {} : { parentId }) };
}

function joinPath(directory: string, file: string): string {
  return directory === '' ? file : `${directory}/${file}`;
}

/** 言語の設定で順番が変わらないように、文字の番号で比べる。 */
function compareUsages(a: PartUsage<unknown>, b: PartUsage<unknown>): number {
  if (a.id !== b.id) return a.id < b.id ? -1 : 1;
  return a.version - b.version || (a.file < b.file ? -1 : 1);
}
