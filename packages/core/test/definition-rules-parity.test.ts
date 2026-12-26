import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { ownValue, resolveDefinition, validateDefinition, type Issue } from '../src/index.js';

/**
 * 帳票定義の検証の結果（重さ・コード・場所・文と、その順）を Java のライブラリ（packages/pdfbox）と突き合わせる。
 * 入力と期待値はリポジトリ最上位の test/parity/definition-rules.json に置き、Java のテスト
 * （DefinitionRulesParityTest）も同じファイルを読む。片方だけを直すと、もう片方のテストが失敗する。
 */

/** 期待する検証結果。message がなければ文を比べない（JSON Schema の形の誤りの文は core と Java で違う）。 */
interface ExpectedIssue {
  readonly severity: Issue['severity'];
  readonly code: string;
  readonly path: string;
  readonly message?: string;
  /** 問題のある部品の id。書いていなければ、結果にも付かないことを確かめる。 */
  readonly componentId?: string;
  /** Java の文だけが違うときの Java の文。core のテストでは使わない。 */
  readonly javaMessage?: string;
}

/** 帳票定義の書き方。definition か、bases の base に with の項目を重ねたもの（最上位の項目ごとに置き換える）。 */
interface DefinitionSpec {
  readonly base?: string;
  readonly with?: Readonly<Record<string, unknown>>;
  readonly definition?: unknown;
}

interface ParityCase extends DefinitionSpec {
  readonly name: string;
  /** 派生定義の基の定義（extends の参照ごと）。あれば resolveDefinition で検証する。 */
  readonly files?: Readonly<Record<string, DefinitionSpec>>;
  readonly issues: readonly ExpectedIssue[];
}

interface DefinitionRulesParity {
  readonly bases: Readonly<Record<string, Readonly<Record<string, unknown>>>>;
  readonly cases: readonly ParityCase[];
}

/** files にない基の定義を読み込もうとしたときの理由（Java のテストと同じ文にして、extends_not_found の文をそろえる）。 */
const NOT_FOUND = 'ファイルがありません';

const parity = JSON.parse(
  readFileSync(new URL('../../../test/parity/definition-rules.json', import.meta.url), 'utf8'),
) as DefinitionRulesParity;

function definitionOf(spec: DefinitionSpec): unknown {
  if (spec.definition !== undefined) return structuredClone(spec.definition);
  const base = spec.base === undefined ? undefined : ownValue(parity.bases, spec.base);
  if (base === undefined) throw new Error(`bases に「${spec.base}」がありません`);
  return { ...structuredClone(base), ...structuredClone(spec.with ?? {}) };
}

async function issuesOf(parityCase: ParityCase): Promise<readonly Issue[]> {
  const input = definitionOf(parityCase);
  const files = parityCase.files;
  if (files === undefined) return validateDefinition(input).issues;
  const result = await resolveDefinition(input, (reference) => {
    const file = ownValue(files, reference);
    return file === undefined
      ? Promise.reject(new Error(NOT_FOUND))
      : Promise.resolve(definitionOf(file));
  });
  return result.issues;
}

/** 比べるための1行。reference に message がなければ文を除く（reference がない、余分な問題は文も載せる）。 */
function summaryOf(issue: ExpectedIssue | Issue, reference: ExpectedIssue | undefined): string {
  const id = issue.componentId === undefined ? '' : `（${issue.componentId}）`;
  const head = `${issue.severity} ${issue.code} ${issue.path}${id}`;
  return reference !== undefined && reference.message === undefined
    ? head
    : `${head} ${issue.message ?? ''}`;
}

describe('帳票定義の検証（Java と同じ結果）', () => {
  it.each(parity.cases)('$name', async (parityCase) => {
    const actual = await issuesOf(parityCase);
    const expected = parityCase.issues;
    expect(actual.map((issue, index) => summaryOf(issue, expected[index]))).toEqual(
      expected.map((issue) => summaryOf(issue, issue)),
    );
  });

  it('文を比べないのは形の誤りだけ', () => {
    const withoutMessage = parity.cases.flatMap((parityCase) =>
      parityCase.issues.filter((issue) => issue.message === undefined),
    );
    expect(withoutMessage.filter((issue) => issue.code !== 'schema.invalid')).toEqual([]);
  });
});
