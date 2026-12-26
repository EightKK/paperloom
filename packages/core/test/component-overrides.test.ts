import { describe, expect, it } from 'vitest';
import parity from '../../../test/parity/component-overrides.json' with { type: 'json' };
import {
  applyVariant,
  ownValue,
  resolveDefinition,
  validateDefinition,
  withPartSources,
  type FormDefinition,
  type FormVariant,
  type Issue,
  type ResolvedOverride,
} from '../src/index.js';

/**
 * 派生定義の部品の上書き。入力と期待値は test/parity/component-overrides.json で、
 * Java のテスト（ComponentOverridesParityTest）も同じファイルを読む。
 */

interface OverrideCase {
  readonly name: string;
  readonly definition: FormVariant;
  readonly files: Readonly<Record<string, unknown>>;
  readonly issues: readonly Issue[];
  readonly codesOnly?: boolean;
  readonly overrides?: readonly ResolvedOverride[];
  readonly body?: unknown;
}

const CASES = parity.cases as unknown as readonly OverrideCase[];

function resolveCase({ definition, files }: OverrideCase) {
  return resolveDefinition(definition, async (reference) => ownValue(files, reference));
}

const placeOf = ({ severity, code, path }: Issue) => ({ severity, code, path });

describe('部品の上書き（Java と共通の事例）', () => {
  it.each(CASES)('$name', async (parityCase) => {
    const { issues, codesOnly, overrides, body } = parityCase;
    const result = await resolveCase(parityCase);
    if (codesOnly === true) {
      expect(result.issues.map(placeOf)).toEqual(issues.map(placeOf));
      return;
    }
    expect(result.issues).toEqual(issues);
    expect(result.ok).toBe(body !== undefined);
    if (!result.ok) return;
    expect(result.overrides).toEqual(overrides);
    expect(result.value.body).toEqual(body);
    // 重ねた後の定義は、派生定義でも共通部品を使う定義でもないので、そのまま検証と描画に渡せる。
    expect(validateDefinition(result.value).issues).toEqual([]);
  });
});

describe('部品の上書き', () => {
  it('基の帳票定義は変えないので、同じ基の別の帳票には影響しない', async () => {
    const [first] = CASES;
    const before = JSON.stringify(first!.files);
    await resolveCase(first!);
    expect(JSON.stringify(first!.files)).toBe(before);
    const other = { ...first!.definition, id: 'slipB', overrides: undefined };
    const result = await resolveCase({ ...first!, definition: other });
    if (!result.ok) throw new Error('検証に通るはず');
    expect(JSON.stringify(result.value.body)).toContain('images/a.png');
  });

  it('名前の __proto__ は、名前の誤りとして知らせる', async () => {
    const overrides = JSON.parse('{"__proto__":{"xMm":1}}') as FormVariant['overrides'];
    const definition = { ...CASES[0]!.definition, overrides };
    const { issues } = await resolveCase({ ...CASES[0]!, definition });
    expect(issues.map(({ code, path }) => `${code} ${path}`)).toEqual([
      'schema.invalid /overrides/__proto__',
    ]);
  });

  it('applyVariant だけを使うときも、部品を上書きする', () => {
    const base = {
      body: { type: 'box', children: [{ type: 'spacer', id: 'gap', heightMm: 5 }] },
    } as unknown as FormDefinition;
    const variant = { overrides: { gap: { heightMm: 8 } } } as unknown as FormVariant;
    expect(applyVariant(base, variant).body).toMatchObject({ children: [{ heightMm: 8 }] });
  });

  it('描画の診断は、上書きした部品でなければ共通部品のファイルを添える', async () => {
    const result = await resolveCase(CASES[0]!);
    if (!result.ok) throw new Error('検証に通るはず');
    const at = (path: string): Issue => ({
      ...{ severity: 'warning', code: 'render.text_overflow', message: '' },
      path,
    });
    const issues = [at('/body/children/1/children/0'), at('/body/children/1/children/1')];
    expect(withPartSources(issues, result).map(({ source }) => source?.path)).toEqual([
      undefined,
      '/body/children/1',
    ]);
  });
});
