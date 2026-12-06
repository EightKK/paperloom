import type { FormDefinition } from '../definition/form-definition.js';
import type { FieldSpec } from '../definition/inputs.js';
import {
  describeField,
  headerOf,
  listLabelOf,
  pascalCaseOf,
  rowTypeNamesOf,
  titleOf,
  uniqueName,
} from './generate-types-common.js';
import { isJavaPackageName, JAVA_RESERVED } from './java-names.js';

/**
 * 帳票定義の inputs から、印字データの Java の record を作る（npm run generate-types の --java）。
 * 項目・一覧の名前は英字で始まれば何でも書けるので、Java で使えない名前や、生成する名前と重なる名前は、
 * 後ろに _ を付けて部品の名前にする。印字データのキーには、元の名前を使う。
 */

const JAVA_TYPES: Readonly<Record<FieldSpec['type'], string>> = {
  string: 'String',
  number: 'Number',
  date: 'LocalDate',
};

/** 1件の record の部品（values）と、引数のないメソッド（toFormData）。一覧の部品の名前はこれと重ねない。 */
const DATA_RECORD_MEMBERS = ['values', 'toFormData'];

/**
 * Paperloom の FormData。帳票の id が form だと、作る record の名前も FormData になるので、
 * import せずに完全な名前で書く。
 */
const PAPERLOOM_FORM_DATA = 'dev.paperloom.pdf.definition.FormData';

export interface JavaTypeOptions {
  /** パッケージの名前（例：com.example.forms）。Java のパッケージの名前でなければ例外にする。 */
  readonly packageName: string;
}

/** 作る record 1つ分（Values か、一覧の1行）。 */
interface RecordPlan {
  readonly typeName: string;
  readonly comment: string;
  readonly fields: readonly (readonly [string, FieldSpec])[];
  /** 項目名から部品の名前。 */
  readonly names: ReadonlyMap<string, string>;
}

/** 一覧1つ分。 */
interface ListPlan {
  readonly list: string;
  readonly label: string;
  /** 1件の record での、この一覧の部品の名前。 */
  readonly component: string;
  readonly row: RecordPlan;
}

/**
 * Java の record を作る。toFormData() で Paperloom の描画・検証に渡す FormData にする。
 * 数値は Number（Integer・Long・BigDecimal などを渡せる）、日付は LocalDate。
 *
 * @throws packageName が Java のパッケージの名前でないとき（呼び出し方の誤り）
 * @example generateJavaRecord(definition, { packageName: 'com.example.forms' }) // public record DeliveryNoteData(...)
 */
export function generateJavaRecord(definition: FormDefinition, options: JavaTypeOptions): string {
  if (!isJavaPackageName(options.packageName)) {
    // package 文にそのまま書くので、改行や ; を含む値でコードが紛れ込まないよう、呼び出し方の誤りにする。
    throw new Error(
      `パッケージの名前 ${JSON.stringify(options.packageName)} は、Java のパッケージの名前になりません`,
    );
  }
  const name = `${pascalCaseOf(definition.id)}Data`;
  const values = recordPlanOf('Values', '1枚に1つずつある項目。', definition.inputs.values ?? {});
  const lists = listPlansOf(definition);
  const components = [
    'Values values',
    ...lists.map((plan) => `List<${plan.row.typeName}> ${plan.component}`),
  ];
  const lines = [
    ...javaFileHeader(definition, options),
    '/**',
    ` * 「${titleOf(definition)}」の印字データ（1件）。toFormData() で Paperloom に渡す形にする。`,
    ' *',
    ' * @param values 1枚に1つずつある項目',
    ...lists.map((plan) => ` * @param ${plan.component} ${plan.label}（null は行なし）`),
    ' */',
    `public record ${name}(${components.join(', ')}) {`,
    '',
    ...javaRecord(values),
    ...lists.flatMap((plan) => javaRecord(plan.row)),
    ...javaToFormData(name, values, lists),
    ...javaRowMaps(lists),
    ...JAVA_PUT,
    '}',
    '',
  ];
  return lines.join('\n');
}

/** 項目名から部品の名前への対応（帳票定義の順に決める）。 */
function componentNamesOf(
  keys: readonly string[],
  used: readonly string[] = [],
): ReadonlyMap<string, string> {
  const taken = new Set(used);
  return new Map(keys.map((key) => [key, uniqueName(key, taken, JAVA_RESERVED)]));
}

function nameIn(names: ReadonlyMap<string, string>, key: string): string {
  return names.get(key) ?? key;
}

function recordPlanOf(
  typeName: string,
  comment: string,
  fields: Readonly<Record<string, FieldSpec>>,
): RecordPlan {
  const entries = Object.entries(fields);
  const names = componentNamesOf(entries.map(([key]) => key));
  return { typeName, comment, fields: entries, names };
}

function listPlansOf(definition: FormDefinition): ListPlan[] {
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

/** パッケージ・作ったことの説明・import。 */
function javaFileHeader(definition: FormDefinition, options: JavaTypeOptions): string[] {
  return [
    `package ${options.packageName};`,
    '',
    headerOf(definition, '//'),
    '',
    'import java.time.LocalDate;',
    'import java.util.LinkedHashMap;',
    'import java.util.List;',
    'import java.util.Map;',
    '',
  ];
}

function javaRecord(plan: RecordPlan): string[] {
  const parameters = plan.fields.map(
    ([key, spec]) => `${JAVA_TYPES[spec.type]} ${nameIn(plan.names, key)}`,
  );
  return [
    '  /**',
    `   * ${plan.comment}`,
    ...(plan.fields.length === 0 ? [] : ['   *']),
    ...plan.fields.map(
      ([key, spec]) => `   * @param ${nameIn(plan.names, key)} ${describeField(spec, key)}`,
    ),
    '   */',
    `  public record ${plan.typeName}(${parameters.join(', ')}) {}`,
    '',
  ];
}

/**
 * toFormData()。一覧の部品は this. を付けて参照する（一覧の名前が valueMap・listMap でも、
 * メソッドの中の変数と取り違えない）。
 */
function javaToFormData(name: string, values: RecordPlan, lists: readonly ListPlan[]): string[] {
  return [
    '  /** Paperloom の描画・検証に渡す形にする。null の項目は入れず、日付は YYYY-MM-DD の文字列にする。 */',
    `  public ${PAPERLOOM_FORM_DATA} toFormData() {`,
    '    Map<String, Object> valueMap = new LinkedHashMap<>();',
    ...values.fields.map(
      ([key]) => `    put(valueMap, "${key}", values.${nameIn(values.names, key)}());`,
    ),
    '    Map<String, List<Map<String, Object>>> listMap = new LinkedHashMap<>();',
    ...lists.map(
      (plan) =>
        `    listMap.put("${plan.list}", this.${plan.component} == null ? List.of() : this.${plan.component}.stream().map(${name}::${plan.list}RowMap).toList());`,
    ),
    `    return new ${PAPERLOOM_FORM_DATA}(valueMap, listMap);`,
    '  }',
    '',
  ];
}

/** 一覧の1行を、印字データの1行（項目名から値の Map）にするメソッド。 */
function javaRowMaps(lists: readonly ListPlan[]): string[] {
  return lists.flatMap((plan) => [
    `  private static Map<String, Object> ${plan.list}RowMap(${plan.row.typeName} row) {`,
    '    Map<String, Object> map = new LinkedHashMap<>();',
    ...plan.row.fields.map(
      ([key]) => `    put(map, "${key}", row.${nameIn(plan.row.names, key)}());`,
    ),
    '    return map;',
    '  }',
    '',
  ]);
}

const JAVA_PUT = [
  '  private static void put(Map<String, Object> map, String key, Object value) {',
  '    if (value instanceof LocalDate date) {',
  '      map.put(key, date.toString());',
  '    } else if (value != null) {',
  '      map.put(key, value);',
  '    }',
  '  }',
];
