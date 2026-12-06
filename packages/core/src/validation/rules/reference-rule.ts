import type {
  Component,
  FixedTableComponent,
  TableComponent,
} from '../../definition/components.js';
import { tableCellsOf } from '../../definition/table-columns.js';
import type { FormDefinition } from '../../definition/form-definition.js';
import type { ListSpec } from '../../definition/inputs.js';
import { parseFieldReference, type FieldReference } from '../../values/field-reference.js';
import { textNameOf } from '../../values/resolve-label.js';
import { createError, type Issue } from '../issue.js';
import type { ComponentVisit } from '../walk-components.js';
import type { DefinitionRule } from './definition-rule.js';
import { ownValue } from '../../values/own-value.js';

/**
 * 部品が参照する項目・一覧が inputs にあるか、参照がその帳票で使えるかを確かめる。
 */
export const referenceRule: DefinitionRule = (definition, visits) => [
  ...visits.flatMap((visit) => checkComponent(definition, visit)),
  ...checkDuplicateIds(visits),
];

function checkComponent(definition: FormDefinition, visit: ComponentVisit): Issue[] {
  const { component, path } = visit;
  switch (component.type) {
    case 'text':
    case 'barcode':
      return [
        ...checkTextSource(component, path),
        ...checkScopeReference(definition, component.field, `${path}/field`),
      ];
    case 'image':
      return checkImageSource(definition, component, path);
    case 'table':
    case 'fixedTable':
      return [
        ...checkTableColumns(definition, component, path),
        ...checkColumnHeaders(definition, component, path),
      ];
    default:
      return [];
  }
}

function checkTextSource(component: Component, path: string): Issue[] {
  if (component.type !== 'text' && component.type !== 'barcode') {
    return [];
  }
  const sourceCount = Number(component.text !== undefined) + Number(component.field !== undefined);
  if (sourceCount === 1) {
    return [];
  }
  return [
    createError(
      'schema.exactly_one_of',
      path,
      `${component.type} には text か field のどちらか1つを指定してください`,
    ),
  ];
}

/** image は src か field のどちらか1つ。field は inputs.values の項目だけ（$ の参照は画像のパスにならない）。 */
function checkImageSource(
  definition: FormDefinition,
  component: Extract<Component, { type: 'image' }>,
  path: string,
): Issue[] {
  if ((component.src === undefined) === (component.field === undefined)) {
    return [
      createError(
        'schema.exactly_one_of',
        path,
        'image には src（帳票定義の画像）か field（印字データの値で選ぶ画像）のどちらか1つを指定してください',
      ),
    ];
  }
  if (component.field === undefined) {
    return [];
  }
  if (component.field.startsWith('$')) {
    return [
      createError(
        'reference.invalid_syntax',
        `${path}/field`,
        'image の field には inputs.values の項目名だけを指定できます',
      ),
    ];
  }
  return checkScopeReference(definition, component.field, `${path}/field`);
}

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

function checkTextExists(definition: FormDefinition, name: string, path: string): Issue[] {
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

function checkListExists(definition: FormDefinition, list: string, path: string): Issue[] {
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

function checkTableColumns(
  definition: FormDefinition,
  component: Component,
  path: string,
): Issue[] {
  if (component.type !== 'table' && component.type !== 'fixedTable') {
    return [];
  }
  const spec = findList(definition, component.source);
  if (spec === undefined) {
    return checkListExists(definition, component.source, `${path}/source`);
  }
  return tableCellsOf(component).flatMap(({ cell, pointer }) =>
    checkRowField(component.source, spec, cell.field, `${path}${pointer}/field`),
  );
}

/**
 * 一覧の行の項目名（表の列の field、行の書式の条件の field）が、一覧の fields にあるか。
 * 一覧そのものがないときは、表の source の誤りとして別に知らせるので、ここでは何も返さない。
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

/** 列の見出し（下段の見出しも）に「$text.名前」と書いたとき、その文言が texts にあるか。 */
function checkColumnHeaders(
  definition: FormDefinition,
  table: TableComponent | FixedTableComponent,
  path: string,
): Issue[] {
  return tableCellsOf(table).flatMap(({ cell, pointer }) => {
    const name = textNameOf(cell.header);
    return name === undefined ? [] : checkTextExists(definition, name, `${path}${pointer}/header`);
  });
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

function checkDuplicateIds(visits: readonly ComponentVisit[]): Issue[] {
  const seen = new Set<string>();
  const issues: Issue[] = [];
  for (const { component, path } of visits) {
    if (component.id === undefined) continue;
    if (seen.has(component.id)) {
      issues.push(
        createError(
          'reference.duplicate_id',
          `${path}/id`,
          `id「${component.id}」が重複しています`,
        ),
      );
    }
    seen.add(component.id);
  }
  return issues;
}
