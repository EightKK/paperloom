import type { FormDefinition } from '../definition/form-definition.js';
import type { FieldSpec } from '../definition/inputs.js';
import { describeField, headerOf, pascalCaseOf, titleOf } from './generate-types-common.js';
import { isJavaPackageName } from './java-names.js';
import {
  listPlansOf,
  nameIn,
  recordPlanOf,
  type ListPlan,
  type RecordPlan,
} from './java-record-plan.js';

/**
 * 帳票定義の inputs から、印字データの Java の record を作る（npm run generate-types の --java）。
 * record と部品の名前は java-record-plan.ts で決め、ここではその名前で Java のコードを書く。
 * 印字データのキーには、項目・一覧の元の名前を使う。
 */

const JAVA_TYPES: Readonly<Record<FieldSpec['type'], string>> = {
  string: 'String',
  number: 'Number',
  date: 'LocalDate',
  datetime: 'LocalDateTime',
  time: 'LocalTime',
};

/**
 * Paperloom の FormData。帳票の id が form だと、作る record の名前も FormData になるので、
 * import せずに完全な名前で書く。
 */
const PAPERLOOM_FORM_DATA = 'dev.paperloom.pdf.definition.FormData';

/**
 * 一覧が null のときの空の一覧。式の中の List は、同じ名前の部品（一覧の名前が List のとき）に取り違えられ
 * javac が失敗するので、パッケージから完全な名前で書く（型の名前が使われる new X<>() や X<T> は、部品と取り違えない）。
 * パッケージの java が部品に取り違えられないよう、部品の名前に java は使わない（java-names.ts）。
 */
const EMPTY_LIST = 'java.util.List.of()';

export interface JavaTypeOptions {
  /** パッケージの名前（例：com.example.forms）。Java のパッケージの名前でなければ例外にする。 */
  readonly packageName: string;
}

/**
 * Java の record を作る。toFormData() で Paperloom の描画・検証に渡す FormData にする。
 * 数値は Number（Integer・Long・BigDecimal などを渡せる）、日付は LocalDate、日時は LocalDateTime、時刻は LocalTime。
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
    ...javaToFormData(values, lists),
    ...javaRowMaps(lists),
    ...JAVA_PUT,
    '}',
    '',
  ];
  return lines.join('\n');
}

/** パッケージ・作ったことの説明・import。 */
function javaFileHeader(definition: FormDefinition, options: JavaTypeOptions): string[] {
  return [
    `package ${options.packageName};`,
    '',
    headerOf(definition, '//'),
    '',
    'import java.time.LocalDate;',
    'import java.time.LocalDateTime;',
    'import java.time.LocalTime;',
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
 * メソッドの中の変数と取り違えない）。行を Map にするメソッドは、record の名前を付けて（OrderData::…）参照しない。
 * 一覧の名前が record と同じだと、record ではなく一覧の部品と読まれ、コンパイルできない。
 */
function javaToFormData(values: RecordPlan, lists: readonly ListPlan[]): string[] {
  return [
    '  /** Paperloom の描画・検証に渡す形にする。null の項目は入れず、日付は YYYY-MM-DD、日時と時刻は秒までの文字列にする。 */',
    `  public ${PAPERLOOM_FORM_DATA} toFormData() {`,
    '    Map<String, Object> valueMap = new LinkedHashMap<>();',
    ...values.fields.map(
      ([key]) => `    put(valueMap, "${key}", values.${nameIn(values.names, key)}());`,
    ),
    '    Map<String, List<Map<String, Object>>> listMap = new LinkedHashMap<>();',
    ...lists.map(
      (plan) =>
        `    listMap.put("${plan.list}", this.${plan.component} == null ? ${EMPTY_LIST} : this.${plan.component}.stream().map(row -> ${plan.list}RowMap(row)).toList());`,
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
  // 秒より細かい部分（ナノ秒）は印字データの形にないので切り捨てる。toString は 0 秒なら HH:mm で書く（受け付ける形）。
  '    } else if (value instanceof LocalDateTime dateTime) {',
  '      map.put(key, dateTime.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString());',
  '    } else if (value instanceof LocalTime time) {',
  '      map.put(key, time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString());',
  '    } else if (value != null) {',
  '      map.put(key, value);',
  '    }',
  '  }',
];
