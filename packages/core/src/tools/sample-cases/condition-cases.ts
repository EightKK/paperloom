import type { Condition } from '../../definition/condition.js';
import type { FormData, Row, ScalarValue } from '../../definition/form-data.js';
import type { FieldSpec } from '../../definition/inputs.js';
import { ownValue } from '../../values/own-value.js';
import { sourceKeyOf } from '../../validation/content-targets.js';
import { checkFields } from '../../validation/field-checks.js';
import { validateRecords } from '../../validation/validate-data.js';
import { typicalValueOf, type SampleSource } from './baseline-record.js';
import {
  conditionFieldsOf,
  conditionTargetsOf,
  isMet,
  leavesOf,
  type ConditionTarget,
} from './condition-targets.js';
import type { UnmetCondition, ValidSampleCase } from './sample-case.js';
import { createCase } from './valid-cases.js';

/** 条件ごとに、満たすデータと満たさないデータを探して、ほかの規則のデータで試していないものを補う。 */

/** 1つの条件で試す値の組み合わせの上限。項目の多い条件でも、待たせずに終わる数。 */
const MAX_COMBINATIONS = 2000;
const MS_PER_DAY = 86_400_000;
const ISO_DATE_LENGTH = 'YYYY-MM-DD'.length;

/**
 * @param cases ほかの規則で作ったデータ。これらで試せている条件は、新しく作らない
 * @returns 補ったデータ（なければ空）と、データを見つけられなかった条件
 */
export function conditionCasesOf(
  source: SampleSource,
  cases: readonly ValidSampleCase[],
): { readonly cases: ValidSampleCase[]; readonly unmet: UnmetCondition[] } {
  const { definition } = source;
  const records: FormData[] = [];
  const unmet: UnmetCondition[] = [];
  for (const target of conditionTargetsOf(definition)) {
    for (const outcome of [true, false]) {
      const isCovered = [...cases, { records }].some((item) =>
        isMet(definition, target, outcome, item.records),
      );
      if (isCovered) continue;
      const found = findRecord(source, target, outcome);
      if (found === undefined) unmet.push({ path: target.path, outcome });
      else records.push(found);
    }
  }
  if (records.length === 0) return { cases: [], unmet };
  const description = `条件を満たすときと満たさないとき（${records.length} 件）`;
  return {
    cases: [createCase(source, { id: 'branch', rule: 'branch', description, records })],
    unmet,
  };
}

/** 条件が outcome の結果になる印字データを、条件に出てくる項目の値を変えて探す。 */
function findRecord(
  source: SampleSource,
  target: ConditionTarget,
  outcome: boolean,
): FormData | undefined {
  const { definition } = source;
  const fields = [...conditionFieldsOf(definition, target)];
  const candidates = fields.map(([key, spec]) => candidatesOf(source, target, key, spec));
  for (const combination of combinationsOf(candidates)) {
    const changes = Object.fromEntries(
      fields.map(([key], index) => [key, combination[index] ?? null]),
    );
    const record = withChanges(source, target.list, changes);
    if (!isMet(definition, target, outcome, [record])) continue;
    if (validateRecords(definition, record).issues.length === 0) return record;
  }
  return undefined;
}

function withChanges({ baseline }: SampleSource, list: string | undefined, changes: Row): FormData {
  if (list === undefined) return { ...baseline, values: { ...baseline.values, ...changes } };
  const [first] = ownValue(baseline.lists ?? {}, list) ?? [];
  return { ...baseline, lists: { ...baseline.lists, [list]: [{ ...first, ...changes }] } };
}

/** 項目に試す値。条件に書かれた値と、その前後の値、空。仕様に合わない値は除く。 */
function candidatesOf(
  { baseline, kept }: SampleSource,
  target: ConditionTarget,
  key: string,
  spec: FieldSpec,
): ScalarValue[] {
  const { list } = target;
  const current =
    list === undefined
      ? ownValue(baseline.values ?? {}, key)
      : ownValue(ownValue(baseline.lists ?? {}, list)?.[0] ?? {}, key);
  const place = sourceKeyOf(
    list === undefined ? { kind: 'value', key } : { kind: 'list', list, field: key },
  );
  const written = kept.has(place)
    ? []
    : leavesOf(target.conditionFor(true))
        .filter(({ field }) => field === key)
        .flatMap(operandsOf)
        .flatMap((operand) => valuesAround(spec, operand));
  const typical = kept.has(place) ? [] : [typicalValueOf(spec)];
  const values = [current ?? null, ...written, ...typical, null];
  return [...new Set(values)].filter(
    (value) => checkFields({ [key]: spec }, { [key]: value }, '').length === 0,
  );
}

function operandsOf(leaf: Condition): ScalarValue[] {
  return [
    ...[leaf.equals, leaf.notEquals, leaf.greaterThan, leaf.greaterOrEqual],
    ...[leaf.lessThan, leaf.lessOrEqual, ...(leaf.in ?? []), ...(leaf.notIn ?? [])],
  ].flatMap((operand) => (operand === undefined || operand === null ? [] : [operand]));
}

/** 条件に書かれた値を項目の型に直したものと、大小の比較の境目を試すための前後の値。 */
function valuesAround(spec: FieldSpec, operand: ScalarValue): ScalarValue[] {
  const text = String(operand);
  if (spec.type === 'number') {
    const number = Number(text);
    return [number, number - 1, number + 1];
  }
  const day = Date.parse(text.slice(0, ISO_DATE_LENGTH));
  if (spec.type !== 'date' && spec.type !== 'datetime') return [text];
  if (Number.isNaN(day)) return [text];
  return [0, -1, 1].map(
    (offset) =>
      new Date(day + offset * MS_PER_DAY).toISOString().slice(0, ISO_DATE_LENGTH) +
      text.slice(ISO_DATE_LENGTH),
  );
}

/** 値の組み合わせを、上限まで順に返す。 */
function* combinationsOf(
  candidates: readonly (readonly ScalarValue[])[],
): Generator<ScalarValue[]> {
  const total = candidates.reduce((product, values) => product * values.length, 1);
  for (let index = 0; index < Math.min(total, MAX_COMBINATIONS); index += 1) {
    let rest = index;
    yield candidates.map((values) => {
      const value = values[rest % values.length] ?? null;
      rest = Math.floor(rest / values.length);
      return value;
    });
  }
}
