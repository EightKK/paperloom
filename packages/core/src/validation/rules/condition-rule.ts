import {
  CONDITION_GROUPS,
  CONDITION_OPERATORS,
  type Condition,
} from '../../definition/condition.js';
import type { Component } from '../../definition/components.js';
import type { FormDefinition } from '../../definition/form-definition.js';
import { createError, type Issue } from '../issue.js';
import type { ComponentVisit } from '../../definition/walk-components.js';
import type { DefinitionRule } from './definition-rule.js';
import { checkRowFieldReference } from './list-reference-checks.js';
import { checkScopeReference } from './reference-checks.js';

/** 条件の field の参照を確かめる関数。部品の when と、表の行の書式とで読み方が違う。 */
type FieldCheck = (field: string, path: string) => Issue[];

/**
 * 部品の表示条件（when）と、表の行の書式（rowStyles）・改ページの指定（rowBreaks）の条件の形と参照を確かめる。
 * - 比べる条件は field と演算をちょうど1つ、組み合わせは all・any・not のどれか1つ
 * - when の field の参照が inputs にあり、その帳票で使えること
 * - 行の書式と改ページの指定の field が、表の一覧の行の項目であること
 */
export const conditionRule: DefinitionRule = (definition, visits) => {
  const scopeField: FieldCheck = (field, path) => checkScopeReference(definition, field, path);
  return [
    ...visits.flatMap(({ component, path }) =>
      component.when === undefined
        ? []
        : checkCondition(component.when, `${path}/when`, scopeField),
    ),
    ...(definition.watermark?.when === undefined
      ? []
      : checkCondition(definition.watermark.when, '/watermark/when', scopeField)),
    ...visits.flatMap((visit) => checkRowConditions(definition, visit)),
    ...checkDetailConditions(definition),
  ];
};

/** 一覧の明細の行の条件（inputs.lists の detailWhen）。field はその一覧の行の項目名。 */
function checkDetailConditions(definition: FormDefinition): Issue[] {
  return Object.entries(definition.inputs.lists ?? {}).flatMap(([name, spec]) => {
    if (spec.detailWhen === undefined) {
      return [];
    }
    const rowField: FieldCheck = (field, path) =>
      checkRowFieldReference(definition, name, field, path);
    return checkCondition(spec.detailWhen, `/inputs/lists/${name}/detailWhen`, rowField);
  });
}

function checkRowConditions(
  definition: FormDefinition,
  { component, path }: ComponentVisit,
): Issue[] {
  if (!isTable(component)) {
    return [];
  }
  const rowField: FieldCheck = (field, fieldPath) =>
    checkRowFieldReference(definition, component.source, field, fieldPath);
  const rowBreaks = component.type === 'table' ? (component.rowBreaks ?? []) : [];
  return [
    ...(component.rowStyles ?? []).flatMap((style, index) =>
      checkCondition(style.when, `${path}/rowStyles/${index}/when`, rowField),
    ),
    ...rowBreaks.flatMap(({ when }, index) =>
      checkCondition(when, `${path}/rowBreaks/${index}/when`, rowField),
    ),
  ];
}

function isTable(
  component: Component,
): component is Extract<Component, { type: 'table' | 'fixedTable' }> {
  return component.type === 'table' || component.type === 'fixedTable';
}

function checkCondition(condition: Condition, path: string, checkField: FieldCheck): Issue[] {
  const groups = CONDITION_GROUPS.filter((key) => condition[key] !== undefined);
  const operators = CONDITION_OPERATORS.filter((key) => condition[key] !== undefined);
  if (groups.length === 0) {
    return checkComparison(condition, operators.length, path, checkField);
  }
  if (groups.length > 1 || operators.length > 0 || condition.field !== undefined) {
    return [
      createError(
        'schema.exactly_one_of',
        path,
        'all・any・not は1つだけを書き、field や比べ方と一緒には書けません',
      ),
    ];
  }
  if (condition.not !== undefined) {
    return checkCondition(condition.not, `${path}/not`, checkField);
  }
  const group = condition.all !== undefined ? 'all' : 'any';
  return (condition[group] ?? []).flatMap((child, index) =>
    checkCondition(child, `${path}/${group}/${index}`, checkField),
  );
}

function checkComparison(
  condition: Condition,
  operatorCount: number,
  path: string,
  checkField: FieldCheck,
): Issue[] {
  if (condition.field === undefined || operatorCount !== 1) {
    return [
      createError(
        'schema.exactly_one_of',
        path,
        `when には field と、比べ方（${CONDITION_OPERATORS.join('・')}）のどれか1つを書いてください`,
      ),
    ];
  }
  return checkField(condition.field, `${path}/field`);
}
