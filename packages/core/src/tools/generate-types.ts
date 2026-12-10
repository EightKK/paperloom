import type { FormDefinition } from '../definition/form-definition.js';
import type { FieldSpec } from '../definition/inputs.js';
import {
  describeField,
  headerOf,
  listLabelOf,
  pascalCaseOf,
  rowTypeNamesOf,
  titleOf,
} from './generate-types-common.js';

/**
 * 帳票定義の inputs から、印字データの型を作る。業務のデータを印字データに変える処理（変換の側）で使い、
 * 文字・数値・日付の取り違えや項目名の書き誤りを、コンパイルの時点で見つける。
 * 作ったファイルは手で直さず、帳票定義を変えたら作り直す（npm run generate-types）。
 * このファイルは TypeScript の型を作る。Java の record は generate-java-record.ts が作る。
 */

const TS_TYPES: Readonly<Record<FieldSpec['type'], string>> = {
  string: 'string',
  number: 'number',
  date: 'string',
  datetime: 'string',
  time: 'string',
};

/**
 * TypeScript の型（interface）を作る。必須でない項目は省略でき、null も受け付ける。
 *
 * @example generateTypeScriptTypes(definition) // export interface DeliveryNoteData { ... }
 */
export function generateTypeScriptTypes(definition: FormDefinition): string {
  const name = pascalCaseOf(definition.id);
  const lists = Object.entries(definition.inputs.lists ?? {});
  const rowTypes = rowTypeNamesOf(
    name,
    lists.map(([list]) => list),
  );
  const blocks = [
    headerOf(definition, '//'),
    [
      `/** 「${titleOf(definition)}」の印字データ（1件）。 */`,
      `export interface ${name}Data {`,
      `  readonly values: ${name}Values;`,
      ...(lists.length === 0 ? [] : [`  readonly lists: ${name}Lists;`]),
      '}',
    ].join('\n'),
    tsInterface(`${name}Values`, '1枚に1つずつある項目。', definition.inputs.values ?? {}),
  ];
  if (lists.length > 0) {
    const members = lists.map(
      ([list, spec]) =>
        `  /** ${listLabelOf(spec, list)}${spec.maxRows === undefined ? '' : `（${spec.maxRows} 行まで）`} */\n  readonly ${list}?: readonly ${rowTypes.get(list)}[];`,
    );
    blocks.push(
      ['/** 明細などの一覧。 */', `export interface ${name}Lists {`, ...members, '}'].join('\n'),
    );
    for (const [list, spec] of lists) {
      blocks.push(
        tsInterface(rowTypes.get(list) ?? '', `${listLabelOf(spec, list)}の1行。`, spec.fields),
      );
    }
  }
  return `${blocks.join('\n\n')}\n`;
}

function tsInterface(
  name: string,
  comment: string,
  fields: Readonly<Record<string, FieldSpec>>,
): string {
  const members = Object.entries(fields).map(([key, spec]) => {
    const optional = spec.required === true ? '' : '?';
    const type = spec.required === true ? TS_TYPES[spec.type] : `${TS_TYPES[spec.type]} | null`;
    return `  /** ${describeField(spec, key)} */\n  readonly ${key}${optional}: ${type};`;
  });
  return [`/** ${comment} */`, `export interface ${name} {`, ...members, '}'].join('\n');
}
