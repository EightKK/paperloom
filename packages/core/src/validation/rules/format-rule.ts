import type { Component } from '../../definition/components.js';
import type { FormDefinition } from '../../definition/form-definition.js';
import type { FieldType } from '../../definition/inputs.js';
import { rowTextPartsOf } from '../../definition/table-columns.js';
import type { FormatSpec, ValueFormat } from '../../definition/value-format.js';
import { parseFieldReference } from '../../values/field-reference.js';
import { createError, createWarning, type Issue } from '../issue.js';
import type { DefinitionRule } from './definition-rule.js';
import { ownValue } from '../../values/own-value.js';
import { referenceTypeOf } from '../../values/reference-type.js';
import { resolveFormat } from '../../values/resolve-format.js';
import { hasDateTokens, hasTimeTokens } from '../../values/format-date.js';

/**
 * 部品の書式（format）を確かめる。
 * - 名前で参照した書式が、帳票定義の formats にあるか
 * - 書式の種類が、値の型に合っているか（日付の書式を数値に使っていないか、など）。日付の書式は date・datetime・
 *   time のどれにも使える。時刻（HH・H・hh・mm・ss）を書く書式を date の値に、日付（yyyy・yy・M・d・EEE）を書く書式を
 *   time の値に使うと、その部分は書式の文字のまま出る
 */
export const formatRule: DefinitionRule = (definition, visits) =>
  visits
    .flatMap((visit) => formatTargetsOf(definition, visit.component, visit.path))
    .flatMap((target) => checkFormat(definition, target));

interface FormatTarget {
  readonly format: FormatSpec | undefined;
  /** 書式をかける値の型。参照の誤りなどで分からないときは undefined。 */
  readonly valueType: FieldType | undefined;
  readonly path: string;
}

function formatTargetsOf(
  definition: FormDefinition,
  component: Component,
  path: string,
): FormatTarget[] {
  switch (component.type) {
    case 'text':
      return component.field === undefined
        ? []
        : [
            {
              format: component.format,
              valueType: valueTypeOf(definition, component.field),
              path: `${path}/format`,
            },
          ];
    case 'table':
    case 'fixedTable': {
      const fields = ownValue(definition.inputs.lists, component.source)?.fields ?? {};
      return rowTextPartsOf(component).map(({ cell, pointer }) => ({
        format: cell.format,
        valueType: ownValue(fields, cell.field)?.type,
        path: `${path}${pointer}/format`,
      }));
    }
    default:
      return [];
  }
}

/** text の field の参照が指す値の型。参照の書き方の誤りは reference-rule.ts が知らせるので、ここでは比べない。 */
function valueTypeOf(definition: FormDefinition, field: string): FieldType | undefined {
  const reference = parseFieldReference(field);
  return reference === undefined ? undefined : referenceTypeOf(reference, definition.inputs);
}

function checkFormat(definition: FormDefinition, target: FormatTarget): Issue[] {
  if (target.format === undefined) {
    return [];
  }
  const format = resolveFormat(target.format, definition.formats);
  if (format === undefined) {
    return [
      createError(
        'reference.unknown_format',
        target.path,
        `書式「${String(target.format)}」が帳票定義の formats にありません`,
      ),
    ];
  }
  return checkFormatType(format, target.valueType, target.path);
}

/** 書式の種類が値の型に合うか。日付の書式は date・datetime・time のどれにも使える。 */
function checkFormatType(
  format: ValueFormat,
  valueType: FieldType | undefined,
  path: string,
): Issue[] {
  if (format.type === 'date' && valueType === 'date' && hasTimeTokens(format.pattern)) {
    return [
      createWarning(
        'reference.format_type_mismatch',
        path,
        `時刻（HH・H・hh・mm・ss）を書く日付の書式を date の値に使っています。時刻は書式の文字のまま表示されます。時刻も印字するなら、項目の型を datetime にしてください`,
      ),
    ];
  }
  if (format.type === 'date' && valueType === 'time' && hasDateTokens(format.pattern)) {
    return [
      createWarning(
        'reference.format_type_mismatch',
        path,
        `日付（yyyy・yy・M・d・EEE）を書く書式を time の値に使っています。日付は書式の文字のまま表示されます。日付も印字するなら、項目の型を datetime にしてください`,
      ),
    ];
  }
  const expected: Partial<Record<ValueFormat['type'], readonly FieldType[]>> = {
    date: ['date', 'datetime', 'time'],
    number: ['number'],
  };
  const types = expected[format.type];
  if (types === undefined || valueType === undefined || types.includes(valueType)) {
    return [];
  }
  return [
    createWarning(
      'reference.format_type_mismatch',
      path,
      `${format.type} の書式を ${valueType} の値に使っています。値がそのまま表示されることがあります`,
    ),
  ];
}
