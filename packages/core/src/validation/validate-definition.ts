import { formDefinitionSchema, type FormDefinition } from '../definition/form-definition.js';
import { isVariantInput } from '../definition/form-variant.js';
import { withComponentIds } from './component-ids.js';
import { createError, hasErrors, type Issue, type ValidationResult } from './issue.js';
import { boundsRule } from './rules/bounds-rule.js';
import type { DefinitionRule } from './rules/definition-rule.js';
import { conditionRule } from './rules/condition-rule.js';
import { duplicateIdRule } from './rules/duplicate-id-rule.js';
import { flexHeightRule } from './rules/flex-height-rule.js';
import { formatRule } from './rules/format-rule.js';
import { inputsRule } from './rules/inputs-rule.js';
import { labelSheetRule } from './rules/label-sheet-rule.js';
import { findTooDeepNesting } from './nesting-depth.js';
import { paginationRule } from './rules/pagination-rule.js';
import { paperRule } from './rules/paper-rule.js';
import { placementRule } from './rules/placement-rule.js';
import { referenceRule } from './rules/reference-rule.js';
import { tableBreakRule } from './rules/table-break-rule.js';
import { tableSpanRule } from './rules/table-span-rule.js';
import { sheetOptionsRule } from './rules/sheet-options-rule.js';
import { parseDefinition } from './definition-proto-keys.js';
import { BODY_PATH, walkComponents } from '../definition/walk-components.js';
import { partUseOf, treeOf, walkTree } from './parts/part-tree.js';

/** 意味の検証の一覧。新しい観点を加えるときは、ルールを1つ作ってここに足す。 */
const DEFINITION_RULES: readonly DefinitionRule[] = [
  paperRule,
  inputsRule,
  paginationRule,
  labelSheetRule,
  placementRule,
  boundsRule,
  flexHeightRule,
  referenceRule,
  // 検証結果の順は公開の振る舞い。id の重なりは、部品の参照（referenceRule）の結果の続きに知らせる。
  duplicateIdRule,
  conditionRule,
  formatRule,
  sheetOptionsRule,
  tableBreakRule,
  tableSpanRule,
];

/**
 * 帳票定義を検証する。形の検証（スキーマ）に通ったものだけ、意味の検証を行う。
 * 入れ子が深すぎる入力（MAX_NESTING_DEPTH 段を超える）は、形を確かめる前に schema.invalid を1件だけ返す。
 * 派生定義（extends あり）と共通部品（part）を使う帳票定義は検証できないので、resolveDefinition を使う。
 *
 * @param input JSON を読み込んだだけの、型の付いていない値
 * @returns エラーがなければ ok: true と型の付いた帳票定義。警告は issues に入る
 *
 * @example
 * const result = validateDefinition(JSON.parse(text));
 * if (!result.ok) console.error(result.issues);
 */
export function validateDefinition(input: unknown): ValidationResult<FormDefinition> {
  const result = checkDefinition(input);
  return { ...result, issues: withComponentIds(result.issues, input) };
}

function checkDefinition(input: unknown): ValidationResult<FormDefinition> {
  const tooDeep = findTooDeepNesting(input);
  if (tooDeep !== undefined) {
    return { ok: false, issues: [tooDeep] };
  }
  if (isVariantInput(input)) {
    // 派生定義は基の定義を読み込まないと検証できない。そのまま渡されたときは、使う関数を案内する。
    const message =
      'extends を使う派生定義です。resolveDefinition で基の帳票定義と重ねてから検証してください';
    return {
      ok: false,
      issues: [createError('reference.extends_unresolved', '/extends', message)],
    };
  }
  const parsed = parseDefinition(formDefinitionSchema, input);
  if (!parsed.ok) {
    return parsed;
  }
  const definition = parsed.value;
  const unresolved = findUnresolvedParts(definition);
  if (unresolved.length > 0) {
    return { ok: false, issues: unresolved };
  }
  const visits = walkComponents(definition);
  const issues = DEFINITION_RULES.flatMap((rule) => rule(definition, visits));
  return hasErrors(issues) ? { ok: false, issues } : { ok: true, value: definition, issues };
}

/** 共通部品の中身はファイルを読み込まないと分からない。置き換えずに渡されたときは、使う関数を案内する。 */
function findUnresolvedParts({ body }: FormDefinition): Issue[] {
  return walkTree(treeOf(body), BODY_PATH)
    .filter(({ node }) => partUseOf(node) !== undefined)
    .map(({ path }) =>
      createError(
        'part.unresolved',
        path,
        '共通部品（part）を使う帳票定義です。resolveDefinition で共通部品を組み込んでから検証してください',
      ),
    );
}
