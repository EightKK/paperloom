import type { FormData, ScalarValue } from '../../definition/form-data.js';
import type { FieldSpec } from '../../definition/inputs.js';
import type { FontKey } from '../../definition/fonts.js';
import { sourceKeyOf } from '../../validation/content-targets.js';
import { findUnsupportedCharacters } from '../../validation/font-coverage.js';
import { DEFAULT_SAMPLE_LENGTH, generateSampleData } from '../generate-sample-data.js';
import { clampToLimits, mapRecord, withRowCount, type SampleSource } from './baseline-record.js';
import { expectedPagesOf } from './expected-pages.js';
import type { ValidSampleCase, ValidSampleRule } from './sample-case.js';
import type { Random } from './seeded-random.js';

/** 帳票の仕様に合う印字データを、規則ごとに作る（条件の分岐は condition-cases.ts）。 */

/** flow の帳票で試す最大の行数（maxRows がないとき）。数ページにまたがる数。 */
const DEFAULT_MAX_ROWS = 30;
/** 混ぜて使う文字。幅の違う文字（全角・半角カナ・英数字・記号）を並べて、文字送りと折り返しを確かめる。 */
const MIXED_CHARACTERS = [
  ...'東京都品質検査部アイウエオカンあいうえおんアイウｶﾅﾝABCWMabcgijl0123456789-/.（）・ー々',
];
/** 折り返せる場所のない、幅の広い英字。 */
const WIDE_LATIN = 'W';
/** 年末・年始・うるう日・令和元年の最初の日。時刻は1日の始まりと終わりを含める。 */
const BOUNDARY_DATES = ['2026-12-31', '2027-01-01', '2028-02-29', '2019-05-01'] as const;
const BOUNDARY_TIMES = ['23:59:59', '00:00:00', '12:00:00', '09:05:00'] as const;

export function createCase(
  source: SampleSource,
  parts: {
    readonly id: string;
    readonly rule: ValidSampleRule;
    readonly description: string;
    readonly records: readonly FormData[];
    readonly labelSkip?: number;
  },
): ValidSampleCase {
  const labelSkip = parts.labelSkip ?? 0;
  const expectedPages = expectedPagesOf(source.definition, parts.records, labelSkip);
  return { ...parts, labelSkip, expectedPages };
}

export function plainCasesOf(source: SampleSource, random: Random): ValidSampleCase[] {
  return [
    ...rowCasesOf(source),
    ...textCasesOf(source, random),
    ...emptyCasesOf(source),
    ...numberCasesOf(source),
    ...dateCasesOf(source),
    ...slotCasesOf(source),
  ];
}

/** 行数の境界。決まった行数でページを分ける帳票では、1・2ページの最後の行とその前後を試す。 */
function rowCasesOf(source: SampleSource): ValidSampleCase[] {
  const lists = Object.values(source.definition.inputs.lists ?? {});
  if (lists.length === 0) return [];
  return rowCountsOf(source).map((count) =>
    createCase(source, {
      id: `rows-${count}`,
      rule: 'rows',
      description: `一覧が ${count} 行`,
      records: [withRowCount(source, count)],
    }),
  );
}

function rowCountsOf({ definition }: SampleSource): number[] {
  const { pagination } = definition;
  const lists = definition.inputs.lists ?? {};
  const maxima = Object.values(lists).map(({ maxRows }) => maxRows);
  if (pagination.mode !== 'fixedRows') {
    return [0, 1, Math.max(...maxima.map((maxRows) => maxRows ?? DEFAULT_MAX_ROWS))];
  }
  const { rowsPerPage: size } = pagination;
  const maxRows = Object.entries(lists).find(([name]) => name === pagination.list)?.[1].maxRows;
  const counts = [0, 1, size - 1, size, size + 1, size * 2, size * 2 + 1, maxRows ?? 0];
  return [...new Set(counts)]
    .filter((count) => count <= (maxRows ?? count))
    .sort((left, right) => left - right);
}

/** 文字の幅。上限の長さの漢字・英字と、幅の違う文字の混在。 */
function textCasesOf(source: SampleSource, random: Random): ValidSampleCase[] {
  const { definition, baseline } = source;
  const fontsOf = new Map(
    source.targets.texts.map((target) => [
      sourceKeyOf(target.source),
      target.uses.map(({ font }) => font),
    ]),
  );
  const mixedOf = (length: number, fonts: readonly FontKey[]): string => {
    const characters = MIXED_CHARACTERS.filter((character) =>
      fonts.every((font) => findUnsupportedCharacters(font, character).length === 0),
    );
    return Array.from(
      { length },
      () => characters[Math.floor(random() * characters.length)] ?? WIDE_LATIN,
    ).join('');
  };
  const latin = withTexts(source, (length) => WIDE_LATIN.repeat(length));
  const mixed = withTexts(source, (length, place) => mixedOf(length, fontsOf.get(place) ?? []));
  const cases = [
    [
      'text-widest',
      '最も長い漢字・日付と最も大きい数',
      generateSampleData(definition, { base: baseline }),
    ],
    ['text-latin', '折り返せる場所のない、最も長い英字', latin],
    ['text-mixed', '全角・半角・記号の混在（seed で決まる）', mixed],
  ] as const;
  return cases.map(([id, description, record]) =>
    createCase(source, { id, rule: 'text', description, records: [record] }),
  );
}

function withTexts(
  source: SampleSource,
  textOf: (length: number, place: string) => string,
): FormData {
  return mapRecord(source, (spec, current, where) =>
    spec.type !== 'string' || source.kept.has(sourceKeyOf(where))
      ? current
      : textOf(spec.maxLength ?? DEFAULT_SAMPLE_LENGTH, sourceKeyOf(where)),
  );
}

/** 必須でない項目をすべて空にする。 */
function emptyCasesOf(source: SampleSource): ValidSampleCase[] {
  const record = mapRecord(source, (spec, current) =>
    spec.required === true ? current : spec.type === 'string' ? '' : null,
  );
  const description = '必須でない項目がすべて空';
  return [createCase(source, { id: 'empty', rule: 'empty', description, records: [record] })];
}

function numberCasesOf(source: SampleSource): ValidSampleCase[] {
  if (!hasFieldOf(source, ['number'])) return [];
  const record = mapRecord(source, (spec, current) =>
    spec.type === 'number' ? (spec.min ?? clampToLimits(0, spec)) : current,
  );
  const description = '最も小さい数（下限がない項目は 0）';
  return [createCase(source, { id: 'number-low', rule: 'number', description, records: [record] })];
}

function dateCasesOf(source: SampleSource): ValidSampleCase[] {
  if (!hasFieldOf(source, ['date', 'datetime', 'time'])) return [];
  const records = BOUNDARY_DATES.map((date, index) =>
    mapRecord(source, (spec, current) => dateValueOf(spec, date, BOUNDARY_TIMES[index]) ?? current),
  );
  const description = '年末・年始・うるう日・改元日と、1日の始まりと終わりの時刻';
  return [createCase(source, { id: 'date-boundary', rule: 'date', description, records })];
}

function dateValueOf(spec: FieldSpec, date: string, time = '00:00:00'): ScalarValue | undefined {
  if (spec.type === 'date') return date;
  if (spec.type === 'datetime') return `${date}T${time}`;
  return spec.type === 'time' ? time : undefined;
}

/** ラベル用紙の面の数の境界と、使いかけの用紙の開始面。 */
function slotCasesOf(source: SampleSource): ValidSampleCase[] {
  const { pagination, copies } = source.definition;
  if (pagination.mode !== 'labelSheet') return [];
  const slots = pagination.columns * pagination.rows;
  // 複写式では1件で部の数だけ面を使うので、用紙1枚が埋まる件数の前後を試す。
  const full = Math.max(1, Math.floor(slots / (copies?.length ?? 1)));
  const plans = [1, full - 1, full, full + 1].map((count) => ({ count, labelSkip: 0 }));
  if (slots > 1) plans.push({ count: full, labelSkip: 1 }, { count: 2, labelSkip: slots - 1 });
  const names = new Map(
    plans.filter(({ count }) => count > 0).map((plan) => [`${plan.count}-${plan.labelSkip}`, plan]),
  );
  return [...names.values()].map(({ count, labelSkip }) =>
    createCase(source, {
      id: `slots-${count}${labelSkip === 0 ? '' : `-skip-${labelSkip}`}`,
      rule: 'slots',
      description: `ラベル ${count} 件${labelSkip === 0 ? '' : `・${labelSkip + 1} 面目から`}`,
      records: Array.from({ length: count }, () => source.baseline),
      labelSkip,
    }),
  );
}

function hasFieldOf(source: SampleSource, types: readonly FieldSpec['type'][]): boolean {
  const { values, lists } = source.definition.inputs;
  const specs = [values ?? {}, ...Object.values(lists ?? {}).map(({ fields }) => fields)];
  return specs.flatMap((fields) => Object.values(fields)).some(({ type }) => types.includes(type));
}
