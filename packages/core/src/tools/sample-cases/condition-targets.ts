import type { Condition } from '../../definition/condition.js';
import type { FormData, Row } from '../../definition/form-data.js';
import type { FormDefinition } from '../../definition/form-definition.js';
import type { FieldSpec } from '../../definition/inputs.js';
import { walkComponents } from '../../definition/walk-components.js';
import { paginate } from '../../pagination/paginate.js';
import { evaluateCondition } from '../../values/evaluate-condition.js';
import { parseFieldReference } from '../../values/field-reference.js';
import { ownValue } from '../../values/own-value.js';
import { evaluateRowCondition } from '../../values/row-condition.js';

/** 帳票定義の条件（when・rowStyles・rowBreaks・detailWhen）と、その条件を満たす・満たさないデータの見分け方。 */

/** 満たすときと満たさないときの両方を試す条件。 */
export interface ConditionTarget {
  /** 条件の場所（JSON Pointer）。 */
  readonly path: string;
  /** 行の条件なら、その一覧の名前。帳票の値の条件なら undefined。 */
  readonly list: string | undefined;
  /** outcome の結果になるための条件。親の部品を描かないと見えないので、親の条件も満たすことを含める。 */
  readonly conditionFor: (outcome: boolean) => Condition;
}

export function conditionTargetsOf(definition: FormDefinition): ConditionTarget[] {
  const targets: ConditionTarget[] = [];
  const ancestors = new Map<unknown, Condition[]>();
  for (const { component, path, parent } of walkComponents(definition)) {
    const outer = ancestors.get(parent) ?? [];
    ancestors.set(component, component.when === undefined ? outer : [...outer, component.when]);
    if (component.when !== undefined) {
      targets.push(targetOf(`${path}/when`, undefined, component.when, outer));
    }
    if (component.type !== 'table' && component.type !== 'fixedTable') continue;
    // 行の書式は最初に満たしたものだけを使うので、前の条件を満たさないことも含める。
    (component.rowStyles ?? []).forEach(({ when }, index, styles) => {
      const earlier = styles.slice(0, index).map((style): Condition => ({ not: style.when }));
      targets.push(targetOf(`${path}/rowStyles/${index}/when`, component.source, when, earlier));
    });
    // 改ページの指定は、条件を満たしたものをすべて使う。
    const rowBreaks = component.type === 'table' ? (component.rowBreaks ?? []) : [];
    rowBreaks.forEach(({ when }, index) => {
      targets.push(targetOf(`${path}/rowBreaks/${index}/when`, component.source, when, []));
    });
  }
  const watermark = definition.watermark?.when;
  if (watermark !== undefined) targets.push(targetOf('/watermark/when', undefined, watermark, []));
  for (const [list, { detailWhen }] of Object.entries(definition.inputs.lists ?? {})) {
    if (detailWhen === undefined) continue;
    targets.push(targetOf(`/inputs/lists/${list}/detailWhen`, list, detailWhen, []));
  }
  return targets;
}

function targetOf(
  path: string,
  list: string | undefined,
  when: Condition,
  outer: readonly Condition[],
): ConditionTarget {
  const conditionFor = (outcome: boolean): Condition => ({
    all: [...outer, outcome ? when : { not: when }],
  });
  return { path, list, conditionFor };
}

/** 条件の中の、field と演算を持つもの。 */
export function leavesOf(condition: Condition): Condition[] {
  const children = [
    ...(condition.all ?? []),
    ...(condition.any ?? []),
    ...(condition.not === undefined ? [] : [condition.not]),
  ];
  return children.length === 0 ? [condition] : children.flatMap(leavesOf);
}

/** 条件が印字データの値を参照するなら、その項目の名前と仕様。ページ番号などの参照は含めない。 */
export function conditionFieldsOf(
  definition: FormDefinition,
  target: ConditionTarget,
): Map<string, FieldSpec> {
  const { values, lists } = definition.inputs;
  const specs = target.list === undefined ? values : ownValue(lists ?? {}, target.list)?.fields;
  const fields = new Map<string, FieldSpec>();
  for (const { field } of leavesOf(target.conditionFor(true))) {
    const reference = field === undefined ? undefined : parseFieldReference(field);
    if (reference?.kind !== 'value') continue;
    const spec = ownValue(specs ?? {}, reference.key);
    if (spec !== undefined) fields.set(reference.key, spec);
  }
  return fields;
}

/** 印字データを描いたとき、条件が outcome の結果になるページか行があるか。 */
export function isMet(
  definition: FormDefinition,
  target: ConditionTarget,
  outcome: boolean,
  records: readonly FormData[],
): boolean {
  const condition = target.conditionFor(outcome);
  const { list } = target;
  if (list !== undefined) {
    return records.some(({ lists }) =>
      (ownValue(lists ?? {}, list) ?? []).some((row: Row) => evaluateRowCondition(condition, row)),
    );
  }
  return paginate(definition, records)
    .flatMap(({ scope, labels }) => labels?.map((label) => label.scope) ?? [scope])
    .some((scope) => evaluateCondition(condition, scope));
}
