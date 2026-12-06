import {
  parseFieldReference,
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
 * 部品の field の参照を、inputs の項目名（label）を使って日本語で表す。
 *
 * @example referenceLabelOf('$list.lines.sum.amount', definition) // { label: '金額の合計（明細）', valueType: 'number' }
 */
export function referenceLabelOf(
  reference: string,
  definition: Pick<FormDefinition, 'inputs' | 'texts'>,
): ReferenceLabel {
  const parsed = parseFieldReference(reference);
  const inputs = definition.inputs;
  if (parsed === undefined) {
    return { label: reference, valueType: undefined };
  }
  switch (parsed.kind) {
    case 'value': {
      const spec = inputs.values?.[parsed.key];
      return { label: spec?.label ?? parsed.key, valueType: spec?.type };
    }
    case 'listCount':
      return number(`${listLabelOf(inputs, parsed.list)}の行数`);
    case 'listSum':
      return number(
        `${listFieldLabelOf(inputs, parsed.field, parsed.list)}の合計（${listLabelOf(inputs, parsed.list)}）`,
      );
    case 'pageSum':
      return number(`${listFieldLabelOf(inputs, parsed.field)}の頁計`);
    case 'pageCarriedSum':
      return number(`${listFieldLabelOf(inputs, parsed.field)}の繰越`);
    case 'text':
      return { label: `文言 ${parsed.name}`, valueType: 'string' };
    default:
      return SPECIAL_LABELS[parsed.kind];
  }
}

const number = (label: string): ReferenceLabel => ({ label, valueType: 'number' });

/** 項目を持たない参照の名前。 */
const SPECIAL_LABELS = {
  pageNumber: number('ページ番号'),
  pageCount: number('総ページ数'),
  pageIsLast: { label: '最後のページか', valueType: undefined },
  recordNumber: number('何件目か'),
  recordCount: number('全件数'),
  copyLabel: { label: '部の表示名', valueType: 'string' },
  copyId: { label: '部の名前', valueType: 'string' },
  copyNumber: number('何部目か'),
  copyCount: number('部数'),
} as const satisfies Record<string, ReferenceLabel>;

function listLabelOf(inputs: Inputs, list: string): string {
  return inputs.lists?.[list]?.label ?? list;
}

/**
 * 一覧の行の項目名。一覧を指定しないとき（頁計・繰越）は、その項目を持つ最初の一覧から探す。
 */
export function listFieldLabelOf(inputs: Inputs, field: string, list?: string): string {
  const lists = list === undefined ? Object.values(inputs.lists ?? {}) : [inputs.lists?.[list]];
  for (const spec of lists) {
    const label = spec?.fields[field]?.label;
    if (label !== undefined) return label;
  }
  return field;
}
