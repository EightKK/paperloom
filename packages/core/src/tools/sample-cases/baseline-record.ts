import type { FormData, Row, ScalarValue } from '../../definition/form-data.js';
import type { FormDefinition } from '../../definition/form-definition.js';
import type { FieldSpec } from '../../definition/inputs.js';
import { ownValue } from '../../values/own-value.js';
import {
  contentTargetsOf,
  sourceKeyOf,
  type ContentTargets,
  type ValueSource,
} from '../../validation/content-targets.js';

/** 試験データを作るのに使う、帳票定義から求めたもの。 */
export interface SampleSource {
  readonly definition: FormDefinition;
  readonly targets: ContentTargets;
  /** バーコード・画像に使う項目の場所（sourceKeyOf）。文字を自由に変えられない。 */
  readonly kept: ReadonlySet<string>;
  /** 1項目だけを変えるときの、基になるデータ。どの一覧にも1行以上ある。 */
  readonly baseline: FormData;
}

const TYPICAL_TEXT = '見本';
const TYPICAL_NUMBER = 1234;
const TYPICAL_DATE = '2026-04-01';
const TYPICAL_TIME = '10:30:00';

export function sampleSourceOf(definition: FormDefinition, base: FormData): SampleSource {
  const targets = contentTargetsOf(definition);
  const kept = new Set(
    [...targets.images, ...targets.barcodes.map(({ source }) => source)].map(sourceKeyOf),
  );
  const values = mapFields(definition.inputs.values ?? {}, (key, spec) =>
    baselineValueOf(ownValue(base.values ?? {}, key), spec, kept, { kind: 'value', key }),
  );
  const lists = Object.fromEntries(
    Object.entries(definition.inputs.lists ?? {}).map(([list, { fields }]) => {
      const rows = ownValue(base.lists ?? {}, list) ?? [];
      // 行がないと、行の項目の検査がすべて抜けるので、1行は作る。
      return [
        list,
        (rows.length === 0 ? [{}] : rows).map((row: Row) =>
          mapFields(fields, (field, spec) =>
            baselineValueOf(ownValue(row, field), spec, kept, { kind: 'list', list, field }),
          ),
        ),
      ];
    }),
  );
  return { definition, targets, kept, baseline: { values, lists } };
}

/** 項目の仕様ごとに値を作る。 */
export function mapFields(
  specs: Readonly<Record<string, FieldSpec>>,
  valueOf: (key: string, spec: FieldSpec) => ScalarValue,
): Row {
  return Object.fromEntries(Object.entries(specs).map(([key, spec]) => [key, valueOf(key, spec)]));
}

/** 基の印字データの値。項目ごと書いていないときだけ、よくある値を作る（空の値は、空のまま使う）。 */
function baselineValueOf(
  value: ScalarValue | undefined,
  spec: FieldSpec,
  kept: ReadonlySet<string>,
  source: ValueSource,
): ScalarValue {
  if (value !== undefined) return value;
  return kept.has(sourceKeyOf(source)) ? '' : typicalValueOf(spec);
}

/** 上限・下限に収まる、よくある値。 */
export function typicalValueOf(spec: FieldSpec): ScalarValue {
  switch (spec.type) {
    case 'string':
      return TYPICAL_TEXT.slice(0, spec.maxLength ?? TYPICAL_TEXT.length);
    case 'number':
      return clampToLimits(TYPICAL_NUMBER, spec);
    case 'date':
      return TYPICAL_DATE;
    case 'datetime':
      return `${TYPICAL_DATE}T${TYPICAL_TIME}`;
    case 'time':
      return TYPICAL_TIME;
  }
}

/** 数値を、項目の min・max の範囲に収める。 */
export function clampToLimits(
  value: number,
  { min, max }: { readonly min?: number | undefined; readonly max?: number | undefined },
): number {
  return Math.min(Math.max(value, min ?? value), max ?? Number.MAX_SAFE_INTEGER);
}

/** 1件の印字データの値を、項目ごとに作り直す。行の数は変えない。 */
export function mapRecord(
  { definition, baseline }: SampleSource,
  valueOf: (spec: FieldSpec, current: ScalarValue, source: ValueSource) => ScalarValue,
): FormData {
  const values = mapFields(definition.inputs.values ?? {}, (key, spec) =>
    valueOf(spec, ownValue(baseline.values ?? {}, key) ?? null, { kind: 'value', key }),
  );
  const lists = Object.fromEntries(
    Object.entries(definition.inputs.lists ?? {}).map(([list, { fields }]) => [
      list,
      (ownValue(baseline.lists ?? {}, list) ?? []).map((row) =>
        mapFields(fields, (field, spec) =>
          valueOf(spec, ownValue(row, field) ?? null, { kind: 'list', list, field }),
        ),
      ),
    ]),
  );
  return { values, lists };
}

/** 一覧の行を、基になるデータの行を順に繰り返して count 行にする。行数の上限は超えない。 */
export function withRowCount({ definition, baseline }: SampleSource, count: number): FormData {
  const lists = Object.fromEntries(
    Object.entries(baseline.lists ?? {}).map(([name, rows]) => {
      const maxRows = ownValue(definition.inputs.lists ?? {}, name)?.maxRows ?? count;
      const length = Math.min(count, maxRows);
      return [name, Array.from({ length }, (_, index) => rows[index % rows.length] ?? {})];
    }),
  );
  return { ...baseline, lists };
}
