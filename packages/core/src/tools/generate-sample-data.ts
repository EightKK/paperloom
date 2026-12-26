import type { FormData, Row, ScalarValue } from '../definition/form-data.js';
import type { FormDefinition } from '../definition/form-definition.js';
import type { FieldSpec, ListSpec } from '../definition/inputs.js';
import { rowTextPartsOf } from '../definition/table-columns.js';
import type { DateFormat, FormatSpec } from '../definition/value-format.js';
import { walkComponents } from '../definition/walk-components.js';
import { parseFieldReference } from '../values/field-reference.js';
import { ownValue } from '../values/own-value.js';
import { resolveFormat } from '../values/resolve-format.js';
import { contentTargetsOf, sourceKeyOf } from '../validation/content-targets.js';
import { widestDateOf } from './widest-date.js';

/**
 * 帳票定義の inputs から、いちばん厳しい（長い・大きい・多い）試験用の印字データを作る。
 * 本番の前に render-check で描き、文字のはみ出し・改ページ・頁計の桁あふれを見つけるために使う。
 *
 * | 型 | 作る値 |
 * |---|---|
 * | string | maxLength（なければ 20）文字の漢字（どの書体でも全角の幅いっぱいの文字） |
 * | number | max（なければ 99,999,999 か、それより大きい min）。min が負で、桁の多いほうなら min。安全に扱える整数の範囲に収める |
 * | date | その項目に当てる日付の書式で、いちばん長い文字になる日（書式がなければ 2026-09-30。widest-date.ts） |
 * | 一覧 | maxRows（なければ fixedRows は2ページと1行、それ以外は 30）行 |
 *
 * バーコード・画像（image の field・表の列の image）に使う項目は、長い文字では描けないので、基の印字データの値を使う
 * （基の印字データがなければ空）。
 */

/** 文字の項目の長さ（maxLength がないとき）。 */
export const DEFAULT_SAMPLE_LENGTH = 20;
/** 数値の項目の値（max がないとき）。8桁と3桁区切りで、合計の欄の桁あふれを見つける。 */
const DEFAULT_SAMPLE_NUMBER = 99_999_999;
/** 文字数が数えやすいよう、位置の分かる漢字を繰り返す。 */
const SAMPLE_CHARACTERS = '一二三四五六七八九十';
/** flow などの一覧の行数（maxRows がないとき）。数ページにまたがる数。 */
const DEFAULT_SAMPLE_ROWS = 30;

export interface SampleDataOptions {
  /** バーコード・画像の項目の値を取る印字データ。 */
  readonly base?: FormData | undefined;
}

/** 項目の場所（sourceKeyOf）ごとに、その項目に当てる日付の書式。 */
type DateFormatsByField = ReadonlyMap<string, readonly DateFormat[]>;

/** 値を作るのに使う、帳票定義から求めたもの。 */
interface SampleContext {
  readonly definition: FormDefinition;
  /** 基の印字データの値を使う項目の場所。 */
  readonly kept: ReadonlySet<string>;
  readonly dateFormats: DateFormatsByField;
  readonly base: FormData;
}

export function generateSampleData(
  definition: FormDefinition,
  options: SampleDataOptions = {},
): FormData {
  const context: SampleContext = {
    definition,
    kept: keptFieldsOf(definition),
    dateFormats: dateFormatsByFieldOf(definition),
    base: options.base ?? {},
  };
  const values = Object.fromEntries(
    Object.entries(definition.inputs.values ?? {}).map(([key, spec]) => {
      const place = sourceKeyOf({ kind: 'value', key });
      return [
        key,
        context.kept.has(place)
          ? (ownValue(context.base.values ?? {}, key) ?? '')
          : sampleValueOf(spec, context.dateFormats.get(place)),
      ];
    }),
  );
  const lists = Object.fromEntries(
    Object.entries(definition.inputs.lists ?? {}).map(([name, spec]) => [
      name,
      sampleRowsOf(context, name, spec),
    ]),
  );
  return { values, lists };
}

/** 一覧の行。基の印字データの値を使う項目は、基の行を順に繰り返して使う。 */
function sampleRowsOf(context: SampleContext, name: string, spec: ListSpec): Row[] {
  const baseRows = ownValue(context.base.lists ?? {}, name) ?? [];
  const count = spec.maxRows ?? defaultRowsOf(context.definition, name);
  // 作る値は行によらないので、項目ごとに1回だけ作る（日付は候補の日を書式で文字にして比べるので時間がかかる）。
  const fields = Object.entries(spec.fields).map(([field, fieldSpec]) => {
    const place = sourceKeyOf({ kind: 'list', list: name, field });
    const isKept = context.kept.has(place);
    return {
      field,
      isKept,
      sample: isKept ? '' : sampleValueOf(fieldSpec, context.dateFormats.get(place)),
    };
  });
  return Array.from({ length: count }, (_, index): Row => {
    const baseRow = baseRows[index % Math.max(baseRows.length, 1)] ?? {};
    return Object.fromEntries(
      fields.map(({ field, isKept, sample }) => [
        field,
        isKept ? (ownValue(baseRow, field) ?? '') : sample,
      ]),
    );
  });
}

/** バーコード・画像に使う項目（基の印字データの値を使う）。 */
function keptFieldsOf(definition: FormDefinition): ReadonlySet<string> {
  const targets = contentTargetsOf(definition);
  const sources = [...targets.images, ...targets.barcodes.map((barcode) => barcode.source)];
  return new Set(sources.map(sourceKeyOf));
}

/** text の field と表の列（下段も）で、項目に当てている日付の書式（名前で参照した書式も）。 */
function dateFormatsByFieldOf(definition: FormDefinition): DateFormatsByField {
  const formats = new Map<string, DateFormat[]>();
  const add = (place: string, spec: FormatSpec | undefined): void => {
    const format = resolveFormat(spec, definition.formats);
    if (format?.type === 'date') {
      formats.set(place, [...(formats.get(place) ?? []), format]);
    }
  };
  for (const { component } of walkComponents(definition)) {
    if (component.type === 'text' && component.field !== undefined) {
      const reference = parseFieldReference(component.field);
      if (reference?.kind === 'value') {
        add(sourceKeyOf({ kind: 'value', key: reference.key }), component.format);
      }
    } else if (component.type === 'table' || component.type === 'fixedTable') {
      rowTextPartsOf(component).forEach(({ cell }) =>
        add(sourceKeyOf({ kind: 'list', list: component.source, field: cell.field }), cell.format),
      );
    }
  }
  return formats;
}

/**
 * 日時・時刻の時刻。どの書式でも桁がいちばん多くなる時刻（24時間・12時間のどちらでも2桁の時、2桁の分と秒、午後）。
 * 日時の日付の部分は widestDateOf で選ぶ。
 */
const WIDEST_TIME = '22:58:58';

function sampleValueOf(spec: FieldSpec, dateFormats: readonly DateFormat[] = []): ScalarValue {
  switch (spec.type) {
    case 'string': {
      const length = spec.maxLength ?? DEFAULT_SAMPLE_LENGTH;
      return SAMPLE_CHARACTERS.repeat(Math.ceil(length / SAMPLE_CHARACTERS.length)).slice(
        0,
        length,
      );
    }
    case 'number':
      return sampleNumberOf(spec.min, spec.max);
    case 'date':
      return widestDateOf(dateFormats);
    case 'datetime':
      return `${widestDateOf(dateFormats)}T${WIDEST_TIME}`;
    case 'time':
      return WIDEST_TIME;
  }
}

/**
 * いちばん桁の多い数。min・max の片方だけのときも範囲に入れ、印字データの検証が受け付ける安全に扱える整数の
 * 範囲（Number.MAX_SAFE_INTEGER まで）に収める（min だけが 1e11 なら既定の 99,999,999 は範囲の外、
 * max だけが 1e20 なら max は検証で断られる）。
 */
function sampleNumberOf(min: number | undefined, max: number | undefined): number {
  const lower = Math.max(min ?? Number.MIN_SAFE_INTEGER, Number.MIN_SAFE_INTEGER);
  const upper = Math.min(max ?? Number.MAX_SAFE_INTEGER, Number.MAX_SAFE_INTEGER);
  const largest = Math.min(Math.max(max ?? DEFAULT_SAMPLE_NUMBER, lower), upper);
  return min !== undefined && lower < 0 && String(lower).length > String(largest).length
    ? lower
    : largest;
}

/** fixedRows の一覧は、繰越と最後のページの行を確かめるため2ページと1行。ほかは 30 行。 */
function defaultRowsOf(definition: FormDefinition, list: string): number {
  const { pagination } = definition;
  return pagination.mode === 'fixedRows' && pagination.list === list
    ? pagination.rowsPerPage * 2 + 1
    : DEFAULT_SAMPLE_ROWS;
}
