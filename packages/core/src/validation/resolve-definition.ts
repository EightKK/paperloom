import type { FormDefinition } from '../definition/form-definition.js';
import { errorReasonOf } from '../definition/unknown-value.js';
import {
  applyVariant,
  formVariantSchema,
  isVariantInput,
  type FormVariant,
} from '../definition/form-variant.js';
import { createError, createWarning, type Issue, type ValidationResult } from './issue.js';
import { findTooDeepNesting } from './nesting-depth.js';
import { parseWithSchema } from './schema-issues.js';
import { validateDefinition } from './validate-definition.js';
import { ownValue } from '../values/own-value.js';

/**
 * 基の帳票定義を読み込む関数。extends に書かれた相対パスを受け取り、JSON を読み込んだだけの値を返す。
 * 読み込めないときは例外を投げる。相対パスの解決（URL・ファイル）は利用側が決める。
 */
export type DefinitionLoader = (reference: string) => Promise<unknown>;

const EXTENDS_PATH = '/extends';

/**
 * 帳票定義を検証する。派生定義（extends あり）なら、基の定義を読み込んで重ねてから検証する。
 * 派生定義を扱うアプリは、validateDefinition の代わりにこちらを使う。
 *
 * 派生定義の検証結果の場所（path）は、基の定義と重ねた後の帳票定義での場所になる。
 * /body 以下の場所は、基の定義のファイルの中を指す。
 *
 * @param input JSON を読み込んだだけの、型の付いていない値
 * @param loadBase 基の帳票定義を読み込む関数
 *
 * @example
 * const result = await resolveDefinition(json, (reference) =>
 *   fetch(new URL(reference, definitionUrl)).then((response) => response.json()),
 * );
 */
export async function resolveDefinition(
  input: unknown,
  loadBase: DefinitionLoader,
): Promise<ValidationResult<FormDefinition>> {
  if (!isVariantInput(input)) {
    return validateDefinition(input);
  }
  const tooDeep = findTooDeepNesting(input);
  if (tooDeep !== undefined) {
    return { ok: false, issues: [tooDeep] };
  }
  const variant = parseWithSchema(formVariantSchema, input, 'schema.invalid');
  if (!variant.ok) {
    return variant;
  }
  const base = await loadBaseDefinition(variant.value.extends, loadBase);
  if (!base.ok) {
    return base;
  }
  const overrideIssues = findUnusedOverrides(base.value, variant.value);
  const merged = validateDefinition(applyVariant(base.value, variant.value));
  const issues = [...overrideIssues, ...merged.issues];
  return merged.ok ? { ok: true, value: merged.value, issues } : { ok: false, issues };
}

async function loadBaseDefinition(
  reference: string,
  loadBase: DefinitionLoader,
): Promise<ValidationResult<FormDefinition>> {
  let input: unknown;
  try {
    input = await loadBase(reference);
  } catch (error) {
    return failure(
      'reference.extends_not_found',
      `基の帳票定義「${reference}」を読み込めません：${errorReasonOf(error)}`,
    );
  }
  if (isVariantInput(input)) {
    return failure(
      'reference.extends_chain',
      `基の帳票定義「${reference}」も派生定義です。基にできるのは extends を使っていない帳票定義だけです`,
    );
  }
  const base = validateDefinition(input);
  if (!base.ok) {
    const count = base.issues.filter((issue) => issue.severity === 'error').length;
    return failure(
      'reference.extends_base_invalid',
      `基の帳票定義「${reference}」にエラーが ${count} 件あります。先に基の定義を直してください`,
    );
  }
  // 基の定義の警告は、重ねた後の検証でもう一度出るので、ここでは返さない。
  return { ok: true, value: base.value, issues: [] };
}

function failure(code: Issue['code'], message: string): ValidationResult<FormDefinition> {
  return { ok: false, issues: [createError(code, EXTENDS_PATH, message)] };
}

/** 基の定義にない名前の書式・文言は、本体から参照されないので使われない（名前の書き誤りを見つける）。 */
function findUnusedOverrides(base: FormDefinition, variant: FormVariant): Issue[] {
  const unusedFormats = Object.keys(variant.formats ?? {})
    .filter((name) => ownValue(base.formats, name) === undefined)
    .map((name) =>
      createWarning(
        'reference.unused_override',
        `/formats/${name}`,
        `書式「${name}」は基の帳票定義の formats にないため、使われません`,
      ),
    );
  const unusedTexts = Object.keys(variant.texts ?? {})
    .filter((name) => ownValue(base.texts, name) === undefined)
    .map((name) =>
      createWarning(
        'reference.unused_override',
        `/texts/${name}`,
        `文言「${name}」は基の帳票定義の texts にないため、使われません`,
      ),
    );
  return [...unusedFormats, ...unusedTexts];
}
