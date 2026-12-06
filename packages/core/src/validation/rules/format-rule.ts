import type { Component } from '../../definition/components.js';
import type { FormDefinition } from '../../definition/form-definition.js';
import type { FieldType } from '../../definition/inputs.js';
import { tableCellsOf } from '../../definition/table-columns.js';
import { resolveFormat, type FormatSpec } from '../../definition/value-format.js';
import { parseFieldReference } from '../../values/field-reference.js';
import { createError, createWarning, type Issue } from '../issue.js';
import type { DefinitionRule } from './definition-rule.js';
import { ownValue } from '../../values/own-value.js';

/**
 * 部品の書式（format）を確かめる。
 * - 名前で参照した書式が、帳票定義の formats にあるか
 * - 書式の種類が、値の型に合っているか（日付の書式を数値に使っていないか、など）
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
              valueType: referenceTypeOf(definition, component.field),
              path: `${path}/format`,
            },
          ];
    case 'table':
    case 'fixedTable': {
      const fields = ownValue(definition.inputs.lists, component.source)?.fields ?? {};
      return tableCellsOf(component).map(({ cell, pointer }) => ({
        format: cell.format,
        valueType: ownValue(fields, cell.field)?.type,
        path: `${path}${pointer}/format`,
      }));
    }
    default:
      return [];
  }
}

/**
 * 参照が指す値の型。$page.sum などの集計と番号・数は数値、$text と部の表示名・名前（$copy.label・$copy.id）は文字。
 * Java の検証（ReferenceRules.referenceType）と同じに決める。
 */
function referenceTypeOf(definition: FormDefinition, field: string): FieldType | undefined {
  const reference = parseFieldReference(field);
  switch (reference?.kind) {
    case undefined:
      return undefined;
    case 'value':
      return ownValue(definition.inputs.values, reference.key)?.type;
    case 'text':
    case 'copyLabel':
    case 'copyId':
      return 'string';
    case 'pageIsLast':
      // 真偽値。数値・日付の書式は当たらず、型の決まった項目でもないので比べない。
      return undefined;
    default:
      return 'number';
  }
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
  const expected =
    format.type === 'date' ? 'date' : format.type === 'number' ? 'number' : undefined;
  if (expected === undefined || target.valueType === undefined || target.valueType === expected) {
    return [];
  }
  return [
    createWarning(
      'reference.format_type_mismatch',
      target.path,
      `${format.type} の書式を ${target.valueType} の値に使っています。値がそのまま表示されることがあります`,
    ),
  ];
}
