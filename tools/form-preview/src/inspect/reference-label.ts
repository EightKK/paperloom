import {
  ownValue,
  parseFieldReference,
  referenceTypeOf,
  type FieldReference,
  type FieldType,
  type FormDefinition,
  type Inputs,
} from '@paperloom/core';

/** 参照（field）が何の値かを、人が読める名前と型で表したもの。 */
export interface ReferenceLabel {
  readonly label: string;
  readonly valueType: FieldType | undefined;
}

/**
 * 部品の field の参照を、inputs の項目名（label）を使って日本語で表す。型は core の referenceTypeOf で決める
 * （書式の検証と同じ型を示すため）。
 *
 * @example referenceLabelOf('$list.lines.sum.amount', definition) // { label: '金額の合計（明細）', valueType: 'number' }
 */
export function referenceLabelOf(
  reference: string,
  definition: Pick<FormDefinition, 'inputs' | 'texts'>,
): ReferenceLabel {
  const parsed = parseFieldReference(reference);
  if (parsed === undefined) {
    return { label: reference, valueType: undefined };
  }
  return {
    label: labelOf(parsed, definition.inputs),
    valueType: referenceTypeOf(parsed, definition.inputs),
  };
}

function labelOf(reference: FieldReference, inputs: Inputs): string {
  switch (reference.kind) {
    case 'value':
      return ownValue(inputs.values, reference.key)?.label ?? reference.key;
    case 'listCount':
      return `${listLabelOf(inputs, reference.list)}の行数`;
    case 'listSum':
      return `${listFieldLabelOf(inputs, reference.field, reference.list)}の合計（${listLabelOf(inputs, reference.list)}）`;
    case 'pageSum':
      return `${listFieldLabelOf(inputs, reference.field)}の頁計`;
    case 'pageCarriedSum':
      return `${listFieldLabelOf(inputs, reference.field)}の繰越`;
    case 'text':
      return `文言 ${reference.name}`;
    default:
      return SPECIAL_LABELS[reference.kind];
  }
}

/** 項目を持たない参照の名前。 */
const SPECIAL_LABELS = {
  pageNumber: 'ページ番号',
  pageCount: '総ページ数',
  pageIsLast: '最後のページか',
  recordNumber: '何件目か',
  recordCount: '全件数',
  copyLabel: '部の表示名',
  copyId: '部の名前',
  copyNumber: '何部目か',
  copyCount: '部数',
} as const satisfies Record<string, string>;

function listLabelOf(inputs: Inputs, list: string): string {
  return ownValue(inputs.lists, list)?.label ?? list;
}

/**
 * 一覧の行の項目名。一覧を指定しないとき（頁計・繰越）は、その項目を持つ最初の一覧から探す。
 */
export function listFieldLabelOf(inputs: Inputs, field: string, list?: string): string {
  const lists =
    list === undefined ? Object.values(inputs.lists ?? {}) : [ownValue(inputs.lists, list)];
  for (const spec of lists) {
    const label = spec === undefined ? undefined : ownValue(spec.fields, field)?.label;
    if (label !== undefined) return label;
  }
  return field;
}
