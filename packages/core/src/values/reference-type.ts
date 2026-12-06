import type { FieldType, Inputs } from '../definition/inputs.js';
import type { FieldReference } from './field-reference.js';
import { ownValue } from './own-value.js';

/**
 * 参照が指す値の型。書式の種類が値に合うかの検証（format-rule.ts）と、画面での参照の説明に使う。
 * Java の検証（FormatRule.referenceType）と同じに決める。
 *
 * | 参照 | 型 |
 * |---|---|
 * | 項目名 | inputs.values の型。inputs にない項目は undefined |
 * | $page.sum などの集計、番号・数（$page.number・$record.count・$copy.number など） | number |
 * | $text.名前、部の表示名・名前（$copy.label・$copy.id） | string |
 * | $page.isLast | undefined（真偽値。数値・日付の書式は当たらず、型の決まった項目でもないので比べない） |
 *
 * @param inputs 帳票定義の inputs。項目名の参照の型を引く
 * @example referenceTypeOf({ kind: 'listSum', list: 'lines', field: 'amount' }, definition.inputs) // 'number'
 */
export function referenceTypeOf(
  reference: FieldReference,
  inputs: Pick<Inputs, 'values'>,
): FieldType | undefined {
  switch (reference.kind) {
    case 'value':
      return ownValue(inputs.values, reference.key)?.type;
    case 'text':
    case 'copyLabel':
    case 'copyId':
      return 'string';
    case 'pageIsLast':
      return undefined;
    case 'pageNumber':
    case 'pageCount':
    case 'pageSum':
    case 'pageCarriedSum':
    case 'listCount':
    case 'listSum':
    case 'recordNumber':
    case 'recordCount':
    case 'copyNumber':
    case 'copyCount':
      return 'number';
  }
}
