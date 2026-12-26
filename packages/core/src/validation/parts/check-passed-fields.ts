import type { PartComponent } from '../../definition/components.js';
import type { FormPart } from '../../definition/form-part.js';
import { parseFieldReference } from '../../values/field-reference.js';
import { ownValue } from '../../values/own-value.js';
import type { IssueCode } from '../issue.js';

/** 使う側のファイルで参照できる名前。 */
interface Available {
  readonly fieldTypes: Readonly<Record<string, { readonly type: string }>>;
  readonly texts: Readonly<Record<string, string>>;
}

export interface UseProblem {
  readonly code: IssueCode;
  /** 使う場所の中の、問題のある項目（例：fields/postalCode）。 */
  readonly key: string;
  readonly message: string;
}

/** 使う場所の fields が、共通部品の項目と過不足なく対応し、渡す値の種類が合うことを確かめる。 */
export function checkPassedFields(
  use: PartComponent,
  part: FormPart,
  available: Available,
): UseProblem[] {
  const passed = use.fields ?? {};
  const missing = Object.keys(part.fields ?? {})
    .filter((name) => ownValue(passed, name) === undefined)
    .map((name) => ({
      code: 'part.missing_field' as const,
      key: 'fields',
      message: `共通部品の項目「${name}」に渡す値がありません`,
    }));
  const wrong = Object.entries(passed).flatMap(([name, reference]) =>
    checkPassed(name, reference, part, available),
  );
  return [...missing, ...wrong];
}

function checkPassed(
  name: string,
  reference: string,
  part: FormPart,
  available: Available,
): UseProblem[] {
  const key = `fields/${name}`;
  const expected = ownValue(part.fields, name)?.type;
  if (expected === undefined) {
    const message = `項目「${name}」は共通部品の fields にありません`;
    return [{ code: 'part.unknown_field', key, message }];
  }
  const parsed = parseFieldReference(reference);
  if (parsed?.kind === 'text' && ownValue(available.texts, parsed.name) === undefined) {
    const message = `文言「${parsed.name}」は texts にありません`;
    return [{ code: 'reference.unknown_text', key, message }];
  }
  const actual =
    parsed?.kind === 'text' ? 'string' : ownValue(available.fieldTypes, reference)?.type;
  if (actual === undefined) {
    const message = `項目「${reference}」は使う側の項目にありません`;
    return [{ code: 'reference.unknown_field', key, message }];
  }
  if (actual !== expected) {
    const message = `共通部品の項目「${name}」は ${expected} ですが、渡す「${reference}」は ${actual} です`;
    return [{ code: 'part.field_type_mismatch', key, message }];
  }
  return [];
}
