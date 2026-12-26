import { BODY_PATH } from '../../definition/walk-components.js';
import { formPartSchema, type FormPart } from '../../definition/form-part.js';
import { parseFieldReference } from '../../values/field-reference.js';
import { ownValue } from '../../values/own-value.js';
import { withComponentIds } from '../component-ids.js';
import { parseDefinition } from '../definition-proto-keys.js';
import { findDuplicates } from '../find-duplicates.js';
import {
  createError,
  hasErrors,
  type Issue,
  type IssueCode,
  type ValidationResult,
} from '../issue.js';
import { findTooDeepNesting } from '../nesting-depth.js';
import { fieldReferencesOf, treeOf, walkTree, type NodeVisit } from './part-tree.js';

/** 使う場所に書く項目。共通部品の中身のいちばん外側には書けない。 */
const KEYS_NOT_IN_BODY = ['id', 'xMm', 'yMm', 'weight', 'when'] as const;

const CONTAINER_TYPES: readonly string[] = ['box', 'stack', 'row'];

/**
 * 共通部品のファイルを、それだけで検証する（形と、中の参照）。使う帳票との組み合わせで決まること
 * （置き場所・大きさ・書式と値の種類の組み合わせ）は、帳票定義の検証（resolveDefinition）が確かめる。
 *
 * @param input JSON を読み込んだだけの、型の付いていない値
 * @example validatePart(JSON.parse(text)).issues
 */
export function validatePart(input: unknown): ValidationResult<FormPart> {
  const tooDeep = findTooDeepNesting(input);
  if (tooDeep !== undefined) {
    return { ok: false, issues: [tooDeep] };
  }
  const parsed = parseDefinition(formPartSchema, input);
  if (!parsed.ok) {
    return { ok: false, issues: withComponentIds(parsed.issues, input) };
  }
  const part = parsed.value;
  const issues = withComponentIds(checkPart(part), input);
  return hasErrors(issues) ? { ok: false, issues } : { ok: true, value: part, issues };
}

function checkPart(part: FormPart): Issue[] {
  const visits = walkTree(treeOf(part.body), BODY_PATH);
  return [
    ...checkRoot(part),
    ...visits.flatMap(checkType),
    ...visits.flatMap((visit) => checkReferences(visit, part)),
    ...checkDuplicateIds(visits),
  ];
}

function checkRoot(part: FormPart): Issue[] {
  const root = treeOf(part.body);
  if (!CONTAINER_TYPES.includes(root.type)) {
    return [
      createError(
        'part.not_supported',
        `${BODY_PATH}/type`,
        '共通部品の body は box・stack・row のどれかにしてください',
      ),
    ];
  }
  return KEYS_NOT_IN_BODY.filter((key) => root[key] !== undefined).map((key) =>
    createError(
      'part.not_supported',
      `${BODY_PATH}/${key}`,
      `共通部品の body に ${key} は書けません。使う場所（type が part の部品）に書いてください`,
    ),
  );
}

function checkType({ node, path }: NodeVisit): Issue[] {
  return node.type === 'table' || node.type === 'fixedTable'
    ? [createError('part.not_supported', path, '共通部品に表（table・fixedTable）は置けません')]
    : [];
}

function checkReferences(visit: NodeVisit, part: FormPart): Issue[] {
  const fields = fieldReferencesOf(visit).flatMap(({ reference, path }) =>
    checkReference(reference, path, part),
  );
  const { format } = visit.node;
  const isUnknownFormat =
    typeof format === 'string' && ownValue(part.formats, format) === undefined;
  return isUnknownFormat
    ? [
        ...fields,
        createError(
          'reference.unknown_format',
          `${visit.path}/format`,
          `書式「${format}」は共通部品の formats にありません`,
        ),
      ]
    : fields;
}

function checkReference(reference: string, path: string, part: FormPart): Issue[] {
  const problem = referenceProblemOf(reference, part);
  return problem === undefined ? [] : [createError(problem.code, path, problem.message)];
}

function referenceProblemOf(
  reference: string,
  { fields, texts }: FormPart,
): { readonly code: IssueCode; readonly message: string } | undefined {
  const parsed = parseFieldReference(reference);
  switch (parsed?.kind) {
    case undefined: {
      const message = `参照「${reference}」の書き方が正しくありません`;
      return { code: 'reference.invalid_syntax', message };
    }
    case 'value': {
      if (ownValue(fields, parsed.key) !== undefined) return undefined;
      const message = `項目「${parsed.key}」は共通部品の fields にありません`;
      return { code: 'reference.unknown_field', message };
    }
    case 'text': {
      if (ownValue(texts, parsed.name) !== undefined) return undefined;
      const message = `文言「${parsed.name}」は共通部品の texts にありません`;
      return { code: 'reference.unknown_text', message };
    }
    case 'listCount':
    case 'listSum':
    case 'pageSum':
    case 'pageCarriedSum': {
      const message = `共通部品では、一覧の件数と合計（${reference}）を使えません`;
      return { code: 'part.not_supported', message };
    }
    default:
      return undefined;
  }
}

function checkDuplicateIds(visits: readonly NodeVisit[]): Issue[] {
  const ids = visits.flatMap(({ node, path }) =>
    node.id === undefined ? [] : [{ id: node.id, path }],
  );
  return findDuplicates(ids, ({ id }) => id).map(({ item }) =>
    createError('reference.duplicate_id', `${item.path}/id`, `id「${item.id}」が重複しています`),
  );
}
