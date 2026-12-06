import type { FormDefinition } from '../../definition/form-definition.js';
import type { ListSpec } from '../../definition/inputs.js';
import { parseFieldReference, type FieldReference } from '../../values/field-reference.js';
import { ownValue } from '../../values/own-value.js';
import { createError, type Issue } from '../issue.js';

/**
 * 参照（部品の field・条件の field・一覧の名前・文言の名前）が inputs や texts にあり、その帳票で使えるかを
 * 確かめる関数。部品の参照（reference-rule.ts）のほか、条件・透かし・ページの分け方のルールも同じ決まりと
 * メッセージで知らせるため、ルールから切り離してここに置く。
 */

/**
 * 印字データ全体から引く参照（部品の field、when の field、透かしの field）を確かめる。
 * 項目名なら inputs.values に、$page.sum などならその帳票で使えるか・指す一覧や項目があるかを確かめる。
 *
 * @param reference 参照の文字列。undefined なら何も確かめない
 * @returns 見つけた問題。なければ空
 * @example checkScopeReference(definition, '$page.number', '/body/children/0/field') // flow の帳票なら reference.page_value_not_available
 */
export function checkScopeReference(
  definition: FormDefinition,
  reference: string | undefined,
  path: string,
): Issue[] {
  if (reference === undefined) {
    return [];
  }
  const parsed = parseFieldReference(reference);
  if (parsed === undefined) {
    return [
      createError(
        'reference.invalid_syntax',
        path,
        `参照「${reference}」の書き方が正しくありません`,
      ),
    ];
  }
  return checkParsedReference(definition, parsed, reference, path);
}

function checkParsedReference(
  definition: FormDefinition,
  reference: FieldReference,
  text: string,
  path: string,
): Issue[] {
  const mode = definition.pagination.mode;
  switch (reference.kind) {
    case 'value':
      return checkValueExists(definition, reference.key, path);
    case 'pageNumber':
    case 'pageCount':
    case 'pageIsLast':
      return mode === 'flow'
        ? [pageValueUnavailable(text, path, 'single・fixedRows・labelSheet')]
        : [];
    case 'pageSum':
    case 'pageCarriedSum':
      if (definition.pagination.mode !== 'fixedRows') {
        return [pageValueUnavailable(text, path, 'fixedRows')];
      }
      return checkNumberField(definition, definition.pagination.list, reference.field, path);
    case 'listCount':
      return checkListExists(definition, reference.list, path);
    case 'listSum':
      return checkNumberField(definition, reference.list, reference.field, path);
    case 'recordNumber':
    case 'recordCount':
      return [];
    case 'text':
      return checkTextExists(definition, reference.name, path);
    case 'copyLabel':
    case 'copyId':
    case 'copyNumber':
    case 'copyCount':
      return checkCopiesExist(definition, text, path);
  }
}

function checkCopiesExist(definition: FormDefinition, text: string, path: string): Issue[] {
  if (definition.copies !== undefined) {
    return [];
  }
  return [
    createError(
      'reference.copy_value_not_available',
      path,
      `「${text}」は copies（複写式の部数）を書いた帳票でだけ使えます`,
    ),
  ];
}

function checkValueExists(definition: FormDefinition, key: string, path: string): Issue[] {
  if (ownValue(definition.inputs.values, key) !== undefined) {
    return [];
  }
  return [
    createError('reference.unknown_field', path, `項目「${key}」が inputs.values にありません`),
  ];
}

/**
 * 文言の名前（$text.名前）が、帳票定義の texts にあるか。
 *
 * @example checkTextExists(definition, 'honorific', '/body/children/0/field') // texts になければ reference.unknown_text
 */
export function checkTextExists(definition: FormDefinition, name: string, path: string): Issue[] {
  if (ownValue(definition.texts, name) !== undefined) {
    return [];
  }
  return [
    createError('reference.unknown_text', path, `文言「${name}」が帳票定義の texts にありません`),
  ];
}

function pageValueUnavailable(text: string, path: string, modes: string): Issue {
  return createError(
    'reference.page_value_not_available',
    path,
    `「${text}」は ${modes} の帳票でだけ使えます`,
  );
}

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

function checkNumberField(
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
