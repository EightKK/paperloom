import type { FormDefinition } from '../../definition/form-definition.js';
import type { ListSpec } from '../../definition/inputs.js';
import { ownValue } from '../../values/own-value.js';
import { createError, type Issue } from '../issue.js';

/**
 * 一覧（inputs.lists）とその行の項目への参照を確かめる関数。表の source・列の field、pagination.list、
 * $list・$page の合計など、一覧を指す参照が同じ決まりとメッセージで知らせるために、ここにまとめる。
 */

/**
 * 一覧の名前（表の source、pagination.list、$list.一覧.count）が inputs.lists にあるか。
 *
 * @example checkListExists(definition, 'lines', '/pagination/list') // なければ reference.unknown_list
 */
export function checkListExists(definition: FormDefinition, list: string, path: string): Issue[] {
  return findList(definition, list) !== undefined
    ? []
    : [createError('reference.unknown_list', path, `一覧「${list}」が inputs.lists にありません`)];
}

/**
 * 合計する項目（$list.一覧.sum.項目、$page.sum.項目など）が、一覧にある number の項目か。
 * 一覧がなければ reference.unknown_list を返す。
 *
 * @example checkNumberField(definition, 'lines', 'amount', '/body/children/0/field')
 */
export function checkNumberField(
  definition: FormDefinition,
  list: string,
  field: string,
  path: string,
): Issue[] {
  const spec = findList(definition, list);
  if (spec === undefined) {
    return checkListExists(definition, list, path);
  }
  const fieldSpec = ownValue(spec.fields, field);
  if (fieldSpec === undefined) {
    return [unknownListField(list, field, path)];
  }
  if (fieldSpec.type !== 'number') {
    return [
      createError(
        'reference.not_a_number_field',
        path,
        `合計できるのは number の項目だけです。「${list}.${field}」は ${fieldSpec.type} です`,
      ),
    ];
  }
  return [];
}

/**
 * 一覧の行の項目名（表の列の field、行の書式・明細の行の条件の field）が、一覧の fields にあるか。
 * 一覧そのものがないときは、表の source などの誤りとして別に知らせるので、ここでは何も返さない。
 *
 * @example checkRowFieldReference(definition, 'lines', 'amount', '/body/children/1/columns/0/field')
 */
export function checkRowFieldReference(
  definition: FormDefinition,
  list: string,
  field: string,
  path: string,
): Issue[] {
  const spec = findList(definition, list);
  return spec === undefined ? [] : checkRowField(list, spec, field, path);
}

function checkRowField(list: string, spec: ListSpec, field: string, path: string): Issue[] {
  if (field.startsWith('$')) {
    return [
      createError(
        'reference.invalid_syntax',
        path,
        '表の列の field と行の書式の条件の field には、一覧の項目名だけを指定できます',
      ),
    ];
  }
  return ownValue(spec.fields, field) === undefined ? [unknownListField(list, field, path)] : [];
}

function unknownListField(list: string, field: string, path: string): Issue {
  return createError(
    'reference.unknown_list_field',
    path,
    `項目「${field}」が一覧「${list}」の fields にありません`,
  );
}

function findList(definition: FormDefinition, list: string): ListSpec | undefined {
  return ownValue(definition.inputs.lists, list);
}
