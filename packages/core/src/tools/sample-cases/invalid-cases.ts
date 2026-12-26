import type { FormData, Row, ScalarValue } from '../../definition/form-data.js';
import { SAFE_NUMBER_LIMIT } from '../../definition/form-data.js';
import type { FieldSpec, FieldType } from '../../definition/inputs.js';
import { isAssetPath } from '../../definition/primitives.js';
import { findBarcodeProblem } from '../../barcode/render-barcode.js';
import { ownValue } from '../../values/own-value.js';
import { sourceKeyOf, type ValueSource } from '../../validation/content-targets.js';
import { findUnsupportedCharacters } from '../../validation/font-coverage.js';
import type { IssueCode } from '../../validation/issue.js';
import type { SampleSource } from './baseline-record.js';
import type { InvalidSampleCase } from './sample-case.js';

/**
 * 帳票の仕様に合わない印字データを、項目と誤りの種類ごとに1件ずつ作る。
 * 想定する診断は、検証の結果からではなく、作った誤りから決める（検証の結果を写すと、検証の漏れに気づけない）。
 */

const WRONG_TYPE_VALUES: Readonly<Record<FieldType, ScalarValue>> = {
  string: 123,
  number: 'abc',
  date: '2026-02-30',
  datetime: '2026-04-01',
  time: '25:00',
};
/** 画像の起点のフォルダの外を指す場所。 */
const OUTSIDE_ASSET_PATH = '../outside.png';
/** バーコードの種類ごとに、作れない値が違うので、順に試す。 */
const BARCODE_TEXTS = ['INVALID!', '1', '(00)123', '見本'];
/** 同梱の書体にない文字の候補。 */
const RARE_CHARACTERS = ['😀', '𓀀'];

/** 1つの誤り。 */
interface Mistake {
  readonly code: IssueCode;
  readonly label: string;
  readonly value: ScalarValue;
}

export function invalidCasesOf(source: SampleSource): InvalidSampleCase[] {
  const { inputs } = source.definition;
  // 誤りのないところの行は少なくてよいので、1行にして速くする。
  const lists = Object.fromEntries(
    Object.entries(source.baseline.lists ?? {}).map(([name, rows]) => [name, rows.slice(0, 1)]),
  );
  const base: FormData = { ...source.baseline, lists };
  const ofValues = Object.entries(inputs.values ?? {}).flatMap(([key, spec]) =>
    fieldCasesOf(source, base, { kind: 'value', key }, spec),
  );
  const ofLists = Object.entries(inputs.lists ?? {}).flatMap(([list, { fields }]) =>
    Object.entries(fields).flatMap(([field, spec]) =>
      fieldCasesOf(source, base, { kind: 'list', list, field }, spec),
    ),
  );
  return [
    ...ofValues,
    ...ofLists,
    ...rowCountCasesOf(source, base),
    ...unknownCasesOf(source, base),
  ];
}

function fieldCasesOf(
  source: SampleSource,
  base: FormData,
  place: ValueSource,
  spec: FieldSpec,
): InvalidSampleCase[] {
  const path = pathOf(place);
  return [...limitMistakesOf(spec), ...contentMistakesOf(source, place, spec)].map(
    ({ code, label, value }) => {
      const others = contentCodesOf(source, place, value).filter((other) => other !== code);
      return {
        id: `${code}:${path}${label}`,
        description: `${path} に ${JSON.stringify(value).slice(0, 40)}`,
        record: withValue(base, place, value),
        expectedIssues: [code, ...others].map((item) => ({ code: item, path })),
      };
    },
  );
}

/** 型・必須・上限と下限の誤り。 */
function limitMistakesOf(spec: FieldSpec): Mistake[] {
  const mistakes: Mistake[] = [
    { code: 'data.type_mismatch', label: '', value: WRONG_TYPE_VALUES[spec.type] },
  ];
  if (spec.required === true) {
    mistakes.push({ code: 'data.missing_required', label: '', value: '' });
  }
  if (spec.type === 'string' && spec.maxLength !== undefined) {
    // 英数字にして、書体にない文字などの別の診断が出ないようにする。
    mistakes.push({ code: 'data.too_long', label: '', value: 'A'.repeat(spec.maxLength + 1) });
  }
  if (spec.type === 'number') {
    const limits = [
      ['（上限）', spec.max === undefined ? undefined : spec.max + 1],
      ['（下限）', spec.min === undefined ? undefined : spec.min - 1],
    ] as const;
    for (const [label, value] of limits) {
      if (value === undefined || Math.abs(value) > SAFE_NUMBER_LIMIT) continue;
      mistakes.push({ code: 'data.out_of_range', label, value });
    }
  }
  return mistakes;
}

/** 画像の場所・バーコードにする値・書体にない文字の誤り。 */
function contentMistakesOf(
  { targets, kept }: SampleSource,
  place: ValueSource,
  spec: FieldSpec,
): Mistake[] {
  if (spec.type !== 'string') return [];
  const key = sourceKeyOf(place);
  const fits = (value: string): boolean => [...value].length <= (spec.maxLength ?? value.length);
  const mistakes: Mistake[] = [];
  if (targets.images.some((image) => sourceKeyOf(image) === key) && fits(OUTSIDE_ASSET_PATH)) {
    mistakes.push({ code: 'data.invalid_asset_path', label: '', value: OUTSIDE_ASSET_PATH });
  }
  const barcode = BARCODE_TEXTS.find((text) => fits(text) && hasBarcodeProblem(targets, key, text));
  if (barcode !== undefined) {
    mistakes.push({ code: 'data.barcode_invalid', label: '', value: barcode });
  }
  const text = targets.texts.find((target) => sourceKeyOf(target.source) === key);
  // 書式が値を別の文字に変えることがあるので、値をそのまま描く部品のある項目だけで試す。
  const plain = text?.uses.find(({ options }) => options.format === undefined);
  const rare = RARE_CHARACTERS.find(
    (character) => plain && findUnsupportedCharacters(plain.font, character).length > 0,
  );
  if (rare !== undefined && !kept.has(key)) {
    mistakes.push({ code: 'data.unsupported_character', label: '', value: rare });
  }
  return mistakes;
}

/** 値の誤りとは別に、バーコード・画像の値として出る診断（長すぎる値はバーコードにもできない、など）。 */
function contentCodesOf(
  { targets }: SampleSource,
  place: ValueSource,
  value: ScalarValue,
): IssueCode[] {
  if (value === null || value === '') return [];
  const key = sourceKeyOf(place);
  const isImage = targets.images.some((image) => sourceKeyOf(image) === key);
  return [
    ...(isImage && typeof value === 'string' && !isAssetPath(value)
      ? (['data.invalid_asset_path'] as const)
      : []),
    ...(hasBarcodeProblem(targets, key, String(value)) ? (['data.barcode_invalid'] as const) : []),
  ];
}

function hasBarcodeProblem(targets: SampleSource['targets'], key: string, value: string): boolean {
  return targets.barcodes.some(
    ({ source, symbology, errorCorrection }) =>
      sourceKeyOf(source) === key &&
      findBarcodeProblem({ symbology, value, errorCorrection }) !== undefined,
  );
}

function rowCountCasesOf(source: SampleSource, base: FormData): InvalidSampleCase[] {
  return Object.entries(source.definition.inputs.lists ?? {}).flatMap(([list, { maxRows }]) => {
    if (maxRows === undefined) return [];
    const [first = {}] = ownValue(base.lists ?? {}, list) ?? [];
    const rows = Array.from({ length: maxRows + 1 }, () => first);
    const path = `/lists/${list}`;
    return [
      {
        id: `data.too_many_rows:${path}`,
        description: `${path} が ${maxRows + 1} 行`,
        record: { ...base, lists: { ...base.lists, [list]: rows } },
        expectedIssues: [{ code: 'data.too_many_rows', path }],
      },
    ];
  });
}

/** 帳票の inputs にない項目と一覧。 */
function unknownCasesOf({ definition }: SampleSource, base: FormData): InvalidSampleCase[] {
  const { values, lists } = definition.inputs;
  const key = unusedNameOf('unknownField', values ?? {});
  const list = unusedNameOf('unknownList', lists ?? {});
  const places: ValueSource[] = [
    { kind: 'value', key },
    ...Object.entries(lists ?? {}).map(([name, { fields }]) => {
      const field = unusedNameOf('unknownField', fields);
      return { kind: 'list', list: name, field } as const;
    }),
  ];
  const ofFields = places.map((place): InvalidSampleCase => {
    const path = pathOf(place);
    return {
      id: `data.unknown_field:${path}`,
      description: `仕様にない項目 ${path}`,
      record: withValue(base, place, 'A'),
      expectedIssues: [{ code: 'data.unknown_field', path }],
    };
  });
  const path = `/lists/${list}`;
  return [
    ...ofFields,
    {
      id: `data.unknown_list:${path}`,
      description: `仕様にない一覧 ${path}`,
      record: { ...base, lists: { ...base.lists, [list]: [] } },
      expectedIssues: [{ code: 'data.unknown_list', path }],
    },
  ];
}

function unusedNameOf(name: string, used: Readonly<Record<string, unknown>>): string {
  return ownValue(used, name) === undefined ? name : unusedNameOf(`${name}X`, used);
}

function withValue(base: FormData, place: ValueSource, value: ScalarValue): FormData {
  if (place.kind === 'value') {
    return { ...base, values: { ...base.values, [place.key]: value } };
  }
  const [first]: readonly Row[] = ownValue(base.lists ?? {}, place.list) ?? [];
  const row: Row = { ...first, [place.field]: value };
  return { ...base, lists: { ...base.lists, [place.list]: [row] } };
}

/** 値の場所（JSON Pointer）。一覧では最初の行。項目の名前には / と ~ を使えないので、そのままつなぐ。 */
function pathOf(place: ValueSource): string {
  return place.kind === 'value' ? `/values/${place.key}` : `/lists/${place.list}/0/${place.field}`;
}
