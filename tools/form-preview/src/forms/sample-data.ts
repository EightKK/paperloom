import type { FieldSpec, FormData, Inputs, Row, ScalarValue } from '@paperloom/core';

/**
 * 印字データがないときに、帳票定義の inputs から見本の印字データを作る。
 * - label：文字の項目に項目名（なければキー）を入れる。どこに何が出るかを見るため
 * - long：文字の項目に長い文字を入れる。枠に収まらないときの見え方（折り返し・縮小）を見るため
 * どちらも inputs の上限（maxLength・min・max・maxRows）を超えない。印字データとして受け付けない値で描くと、
 * 実際には起きないはみ出しを見せてしまうため。long は、上限があればその長さ・値いっぱいにする。
 */

export type SampleStyle = 'label' | 'long';

/** 見本の一覧の行数。表の見え方が分かり、1ページに収まる程度にする。 */
export const SAMPLE_ROW_COUNT = 3;

/** long の見本の文字数（全角）。maxLength がないときに使う。たいていの枠からはみ出す長さにする。 */
const LONG_TEXT_LENGTH = 40;

/** 見本の数値。桁区切りと桁数の見え方が分かる値。 */
const SAMPLE_NUMBER = { label: 1234567, long: 9876543210 } as const;

export function buildSampleRecords(
  inputs: Inputs,
  style: SampleStyle,
  today: Date = new Date(),
): FormData[] {
  const values = mapFields(inputs.values ?? {}, (key, spec) =>
    sampleValueOf(key, spec, style, today),
  );
  const lists = Object.fromEntries(
    Object.entries(inputs.lists ?? {}).map(([name, list]) => [
      name,
      Array.from(
        { length: Math.min(SAMPLE_ROW_COUNT, list.maxRows ?? SAMPLE_ROW_COUNT) },
        (_, index): Row =>
          mapFields(list.fields, (key, spec) => sampleValueOf(key, spec, style, today, index + 1)),
      ),
    ]),
  );
  return [{ values, lists }];
}

function mapFields(
  fields: Readonly<Record<string, FieldSpec>>,
  valueOf: (key: string, spec: FieldSpec) => ScalarValue,
): Record<string, ScalarValue> {
  return Object.fromEntries(Object.entries(fields).map(([key, spec]) => [key, valueOf(key, spec)]));
}

/** 1つの項目の見本の値。一覧の行では、行ごとに値が違って見えるよう行番号を付ける。 */
export function sampleValueOf(
  key: string,
  spec: FieldSpec,
  style: SampleStyle,
  today: Date,
  rowNumber?: number,
): ScalarValue {
  switch (spec.type) {
    case 'number':
      return clamp(SAMPLE_NUMBER[style] + (rowNumber ?? 0), spec.min, spec.max);
    case 'date':
      return isoDateOf(today);
    case 'datetime':
      return `${isoDateOf(today)}T${isoTimeOf(today)}`;
    case 'time':
      return isoTimeOf(today);
    case 'string': {
      const name = spec.label ?? key;
      const text = rowNumber === undefined ? name : `${name}${rowNumber}`;
      const length =
        style === 'long'
          ? (spec.maxLength ?? LONG_TEXT_LENGTH)
          : Math.min([...text].length, spec.maxLength ?? Infinity);
      return repeatTo(text, length);
    }
  }
}

/** text を繰り返し（または切り詰め）、length 文字にする。maxLength と同じく、文字はコードポイントで数える。 */
function repeatTo(text: string, length: number): string {
  const characters = [...text];
  if (characters.length === 0) return '';
  return Array.from({ length }, (_, index) => characters[index % characters.length]).join('');
}

function clamp(value: number, min: number | undefined, max: number | undefined): number {
  return Math.min(Math.max(value, min ?? -Infinity), max ?? Infinity);
}

/** 時と分（HH:mm）。秒は見本にいらないので書かない。 */
function isoTimeOf(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, '0');
  return `${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function isoDateOf(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}
