import type {
  BarcodeComponent,
  FixedTableComponent,
  ImageComponent,
  TableComponent,
  TextComponent,
} from '../../definition/components.js';
import { mergedCellsOf, tableCellsOf } from '../../definition/table-columns.js';
import type { FormDefinition } from '../../definition/form-definition.js';
import { textNameOf } from '../../values/resolve-label.js';
import { createError, type Issue } from '../issue.js';
import type { ComponentVisit } from '../../definition/walk-components.js';
import type { DefinitionRule } from './definition-rule.js';
import { checkExactlyOneOf } from './exactly-one-of.js';
import { checkListExists, checkRowFieldReference } from './list-reference-checks.js';
import { checkScopeReference, checkTextExists } from './reference-checks.js';

/**
 * 部品が参照する項目・一覧・文言が inputs や texts にあるか、参照がその帳票で使えるかを確かめる。
 * 部品の id の重なりは duplicate-id-rule.ts で確かめる。
 */
export const referenceRule: DefinitionRule = (definition, visits) =>
  visits.flatMap((visit) => checkComponent(definition, visit));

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
        ...(component.type === 'table' ? checkColumnContents(component, path) : []),
        ...checkTableColumns(definition, component, path),
        ...checkColumnHeaders(definition, component, path),
        ...(component.type === 'table' ? checkGroup(definition, component, path) : []),
      ];
    default:
      return [];
  }
}

function checkTextSource(component: TextComponent | BarcodeComponent, path: string): Issue[] {
  return checkExactlyOneOf(
    [component.text, component.field],
    path,
    `${component.type} には text か field のどちらか1つを指定してください`,
  );
}

/** image は src か field のどちらか1つ。field は inputs.values の項目だけ（$ の参照は画像のパスにならない）。 */
function checkImageSource(
  definition: FormDefinition,
  component: ImageComponent,
  path: string,
): Issue[] {
  const sourceIssues = checkExactlyOneOf(
    [component.src, component.field],
    path,
    'image には src（帳票定義の画像）か field（印字データの値で選ぶ画像）のどちらか1つを指定してください',
  );
  if (sourceIssues.length > 0 || component.field === undefined) {
    return sourceIssues;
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

/** 1つの列に、バーコードと画像の両方を指定していないか。どちらも省略できる（文字で描く列）ので、両方あるときだけ知らせる。 */
function checkColumnContents(table: TableComponent, path: string): Issue[] {
  return table.columns.flatMap(({ barcode, image }, index) =>
    barcode === undefined || image === undefined
      ? []
      : [
          createError(
            'schema.exactly_one_of',
            `${path}/columns/${index}`,
            '表の列には barcode と image を同時に指定できません。値をバーコードにする列か、値で選ぶ画像を描く列かの、どちらか1つにしてください',
          ),
        ],
  );
}

/** 表の source の一覧があるか。あれば、列（下段も）と横に結合したセルの field がその一覧の行の項目か。 */
function checkTableColumns(
  definition: FormDefinition,
  table: TableComponent | FixedTableComponent,
  path: string,
): Issue[] {
  const listIssues = checkListExists(definition, table.source, `${path}/source`);
  if (listIssues.length > 0) {
    return listIssues;
  }
  return [...tableCellsOf(table), ...mergedCellsOf(table)].flatMap(({ cell, pointer }) =>
    checkRowFieldReference(definition, table.source, cell.field, `${path}${pointer}/field`),
  );
}

/** グループを分ける項目と見出しの項目が、表の一覧の行の項目か。 */
function checkGroup(definition: FormDefinition, table: TableComponent, path: string): Issue[] {
  const { source, group } = table;
  if (group === undefined) return [];
  return [
    ...checkRowFieldReference(definition, source, group.by, `${path}/group/by`),
    ...checkRowFieldReference(definition, source, group.header.field, `${path}/group/header/field`),
  ];
}

/** 列の見出し（下段の見出しと、まとめの見出しも）に「$text.名前」と書いたとき、その文言が texts にあるか。 */
function checkColumnHeaders(
  definition: FormDefinition,
  table: TableComponent | FixedTableComponent,
  path: string,
): Issue[] {
  return headerPartsOf(table).flatMap(({ header, pointer }) => {
    const name = textNameOf(header);
    return name === undefined ? [] : checkTextExists(definition, name, `${path}${pointer}/header`);
  });
}

/** 見出しの文言と、書いた場所。列の見出しの後に、まとめの見出しを並べる。 */
function headerPartsOf(
  table: TableComponent | FixedTableComponent,
): { header: string; pointer: string }[] {
  const groups = (table.headerGroups ?? []).flatMap((tier, tierIndex) =>
    tier.map(({ header }, index) => ({ header, pointer: `/headerGroups/${tierIndex}/${index}` })),
  );
  const cells = tableCellsOf(table).map(({ cell, pointer }) => ({ header: cell.header, pointer }));
  return [...cells, ...groups];
}
