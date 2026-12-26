import { describe, expect, it } from 'vitest';
import parity from '../../../test/parity/form-parts.json' with { type: 'json' };
import {
  ownValue,
  resolveDefinition,
  validateDefinition,
  validatePart,
  type Issue,
  type ResolvedPart,
} from '../src/index.js';

/**
 * 共通部品の展開と検証。入力と期待値は test/parity/form-parts.json で、Java のテスト（FormPartsParityTest）も同じファイルを読む。
 */

interface ResolveCase {
  readonly name: string;
  readonly definition: unknown;
  readonly files: Readonly<Record<string, unknown>>;
  readonly issues: readonly Issue[];
  readonly parts?: readonly ResolvedPart[];
  readonly expanded?: Readonly<Record<string, unknown>>;
}

const CASES = parity.cases as unknown as readonly ResolveCase[];
const PART_CASES = parity.partCases as unknown as readonly {
  readonly name: string;
  readonly part: unknown;
  readonly issues: readonly Issue[];
}[];

function loaderOf(files: Readonly<Record<string, unknown>>, reads: string[] = []) {
  return (reference: string): Promise<unknown> => {
    reads.push(reference);
    const file = ownValue(files, reference);
    return file === undefined
      ? Promise.reject(new Error('ファイルがありません'))
      : Promise.resolve(file);
  };
}

describe('共通部品の展開（Java と共通の事例）', () => {
  it.each(CASES)('$name', async ({ definition, files, issues, parts, expanded }) => {
    const result = await resolveDefinition(definition, loaderOf(files));
    expect(result.issues).toEqual(issues);
    if (parts === undefined) return;
    if (!result.ok) throw new Error('検証に通るはず');
    expect(result.parts).toEqual(parts);
    expect(result.value).toMatchObject(expanded ?? {});
    expect(result.value.body).toEqual(expanded?.['body']);
    // 展開した定義は、共通部品を使わない帳票定義として、そのまま検証と描画に渡せる。
    expect(validateDefinition(result.value).issues).toEqual([]);
  });

  it.each(PART_CASES)('共通部品のファイル：$name', ({ part, issues }) => {
    expect(validatePart(part).issues).toEqual(issues);
  });
});

describe('共通部品の読み込み', () => {
  it('同じファイルは1回だけ読み、入力の帳票定義は変えない', async () => {
    const [{ definition, files } = CASES[0]!] = CASES;
    const before = JSON.stringify(definition);
    const reads: string[] = [];
    await resolveDefinition(definition, loaderOf(files, reads));
    expect(reads).toEqual(['parts/address-v1.json']);
    expect(JSON.stringify(definition)).toBe(before);
  });

  it('入れ子の深すぎる共通部品も、例外にせず part.invalid にする', async () => {
    let body: unknown = { type: 'stack', children: [] };
    for (let depth = 0; depth < 3000; depth += 1) body = { type: 'stack', children: [body] };
    const [{ definition, files } = CASES[0]!] = CASES;
    const part = { ...(files['parts/address-v1.json'] as object), body };
    const result = await resolveDefinition(definition, loaderOf({ 'parts/address-v1.json': part }));
    expect(result.issues.map(({ code }) => code)).toEqual(['part.invalid', 'part.invalid']);
  });

  it('fields の __proto__ は、名前の誤りとして知らせる', () => {
    const part = JSON.parse(
      '{"formatVersion":1,"kind":"part","id":"p","version":1,"title":"p","fields":{"__proto__":{"type":"string"}},"body":{"type":"stack","children":[{"type":"part","id":"q","file":"q.json","version":1,"fields":{"__proto__":"x"}}]}}',
    );
    expect(validatePart(part).issues.map(({ code, path }) => `${code} ${path}`)).toEqual([
      'schema.invalid /fields/__proto__',
      'schema.invalid /body/children/0/fields/__proto__',
    ]);
  });
});
