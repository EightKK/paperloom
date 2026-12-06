import type { FormDefinition } from '../definition/form-definition.js';
import type { FieldSpec } from '../definition/inputs.js';
import { listLabelOf, rowTypeNamesOf, uniqueName } from './generate-types-common.js';
import { JAVA_RESERVED } from './java-names.js';

/**
 * Java の record を作る前に、作る record と部品（record component）の名前を決める（generate-java-record.ts）。
 * 項目・一覧の名前は英字で始まれば何でも書けるので、Java で使えない名前や、生成する名前と重なる名前は、
 * 後ろに _ を付けて部品の名前にする。名前を決める処理とコードを書く処理を分け、それぞれを読みやすくする。
 */

/** 1件の record の部品（values）と、引数のないメソッド（toFormData）。一覧の部品の名前はこれと重ねない。 */
const DATA_RECORD_MEMBERS = ['values', 'toFormData'];

/** 作る record 1つ分（Values か、一覧の1行）。 */
export interface RecordPlan {
  readonly typeName: string;
  readonly comment: string;
  readonly fields: readonly (readonly [string, FieldSpec])[];
  /** 項目名から部品の名前。 */
  readonly names: ReadonlyMap<string, string>;
}

/** 一覧1つ分。 */
export interface ListPlan {
  readonly list: string;
  readonly label: string;
  /** 1件の record での、この一覧の部品の名前。 */
  readonly component: string;
  readonly row: RecordPlan;
}

/** 項目名から部品の名前への対応（帳票定義の順に決める）。 */
function componentNamesOf(
  keys: readonly string[],
  used: readonly string[] = [],
): ReadonlyMap<string, string> {
  const taken = new Set(used);
  return new Map(keys.map((key) => [key, uniqueName(key, taken, JAVA_RESERVED)]));
}

/** 項目名・一覧の名前に対応する部品の名前。 */
export function nameIn(names: ReadonlyMap<string, string>, key: string): string {
  return names.get(key) ?? key;
}

/** 項目の一覧から、作る record 1つ分を決める。 */
export function recordPlanOf(
  typeName: string,
  comment: string,
  fields: Readonly<Record<string, FieldSpec>>,
): RecordPlan {
  const entries = Object.entries(fields);
  const names = componentNamesOf(entries.map(([key]) => key));
  return { typeName, comment, fields: entries, names };
}

/** 帳票定義の一覧ごとに、1件の record での部品の名前と、行の record を決める。 */
export function listPlansOf(definition: FormDefinition): ListPlan[] {
  const lists = Object.entries(definition.inputs.lists ?? {});
  const keys = lists.map(([list]) => list);
  const components = componentNamesOf(keys, DATA_RECORD_MEMBERS);
  const rowTypes = rowTypeNamesOf('', keys);
  return lists.map(([list, spec]) => ({
    list,
    label: listLabelOf(spec, list),
    component: nameIn(components, list),
    row: recordPlanOf(nameIn(rowTypes, list), `${listLabelOf(spec, list)}の1行。`, spec.fields),
  }));
}
