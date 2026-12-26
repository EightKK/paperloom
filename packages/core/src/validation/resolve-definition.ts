import type { FormDefinition } from '../definition/form-definition.js';
import { errorReasonOf } from '../definition/unknown-value.js';
import {
  applyVariant,
  formVariantSchema,
  isVariantInput,
  type FormVariant,
} from '../definition/form-variant.js';
import { createError, createWarning, hasErrors, type Issue } from './issue.js';
import { findTooDeepNesting } from './nesting-depth.js';
import { parseDefinition } from './definition-proto-keys.js';
import { directoryOf, expandParts } from './parts/expand-parts.js';
import { NOTHING_RESOLVED, withPartSources, type ResolvedSources } from './parts/part-sources.js';
import { resolveOverrides } from './resolve-overrides.js';
import { validateDefinition } from './validate-definition.js';
import { ownValue } from '../values/own-value.js';

/**
 * 基の帳票定義と共通部品を読み込む関数。検証する帳票定義のファイルからの相対パスを受け取り、JSON を読み込んだだけの値を返す。
 * 読み込めないときは例外を投げる。相対パスの解決（URL・ファイル）は利用側が決める。
 */
export type DefinitionLoader = (reference: string) => Promise<unknown>;

/** 検証の結果と、帳票に組み込んだ共通部品（parts）、派生定義で変えた部品の属性（overrides）。なければ空。 */
export type ResolvedDefinition =
  | ({
      readonly ok: true;
      readonly value: FormDefinition;
      readonly issues: readonly Issue[];
    } & ResolvedSources)
  | { readonly ok: false; readonly issues: readonly Issue[] };

const EXTENDS_PATH = '/extends';

/**
 * 帳票定義を検証する。派生定義（extends あり）なら、基の定義を読み込んで重ねてから、共通部品（part）を使う定義なら、
 * 共通部品を読み込んで組み込んでから検証する。どちらかを扱うアプリは、validateDefinition の代わりにこちらを使う。
 *
 * 派生定義の検証結果の場所（path）は、基の定義と重ねた後の帳票定義での場所になる。
 * /body 以下の場所は、基の定義のファイルの中を指す。共通部品の中の問題には、共通部品のファイルと場所（source）も付く。
 *
 * @param input JSON を読み込んだだけの、型の付いていない値
 * @param loadBase 基の帳票定義と共通部品を読み込む関数
 *
 * @example
 * const result = await resolveDefinition(json, (reference) =>
 *   fetch(new URL(reference, definitionUrl)).then((response) => response.json()),
 * );
 */
export async function resolveDefinition(
  input: unknown,
  loadBase: DefinitionLoader,
): Promise<ResolvedDefinition> {
  if (!isVariantInput(input)) {
    return resolveForm(input, '', loadBase);
  }
  const tooDeep = findTooDeepNesting(input);
  if (tooDeep !== undefined) {
    return { ok: false, issues: [tooDeep] };
  }
  const variant = parseDefinition(formVariantSchema, input);
  if (!variant.ok) {
    return variant;
  }
  const base = await loadBaseDefinition(variant.value.extends, loadBase);
  if (!base.ok) {
    return base;
  }
  const components = resolveOverrides(base.value, variant.value.overrides ?? {});
  const overrideIssues = [...findUnusedOverrides(base.value, variant.value), ...components.issues];
  if (hasErrors(overrideIssues)) {
    return { ok: false, issues: overrideIssues };
  }
  const resolved = { parts: base.parts, overrides: components.overrides };
  const merged = validateDefinition(applyVariant(base.value, variant.value));
  const issues = [...overrideIssues, ...withPartSources(merged.issues, resolved)];
  return merged.ok ? { ok: true, value: merged.value, issues, ...resolved } : { ok: false, issues };
}

/**
 * 派生定義でない帳票定義を、共通部品を組み込んで検証する。
 *
 * @param directory この帳票定義のフォルダ（検証する帳票定義のファイルから。直下なら空文字）
 */
async function resolveForm(
  input: unknown,
  directory: string,
  load: DefinitionLoader,
): Promise<ResolvedDefinition> {
  const direct = validateDefinition(input);
  if (direct.ok) return { ...direct, ...NOTHING_RESOLVED };
  if (!direct.issues.some(({ code }) => code === 'part.unresolved')) return direct;
  // part.unresolved は形の検証を通った後だけに出るので、帳票定義として扱える。
  const expanded = await expandParts(input as FormDefinition, directory, load);
  if (!expanded.ok) return expanded;
  const resolved = { parts: expanded.parts, overrides: [] };
  const result = validateDefinition(expanded.value);
  const issues = withPartSources(result.issues, resolved);
  return result.ok ? { ok: true, value: result.value, issues, ...resolved } : { ok: false, issues };
}

async function loadBaseDefinition(
  reference: string,
  loadBase: DefinitionLoader,
): Promise<ResolvedDefinition> {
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
  const base = await resolveForm(input, directoryOf(reference), loadBase);
  if (!base.ok) {
    const count = base.issues.filter((issue) => issue.severity === 'error').length;
    return failure(
      'reference.extends_base_invalid',
      `基の帳票定義「${reference}」にエラーが ${count} 件あります。先に基の定義を直してください`,
    );
  }
  // 基の定義の警告は、重ねた後の検証でもう一度出るので、ここでは返さない。
  return { ...base, issues: [] };
}

function failure(code: Issue['code'], message: string): ResolvedDefinition {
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
