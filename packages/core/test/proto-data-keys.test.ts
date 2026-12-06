import { describe, expect, it } from 'vitest';
import { validateDefinition, validateRecords, type FormDefinition } from '../src/index.js';
import { flowDefinition } from './fixtures.js';

/**
 * 印字データのキー __proto__。JSON.parse は自分のキーとして読むが、zod の record は結果に写さずに黙って捨てるため、
 * 仕様にない項目としても知らせず、値の形も確かめていなかった。Java は他のキーと同じに扱うので、
 * 「1abc」のような inputs に書けない名前のキーと同じ結果にする。
 */

function definitionOf(input: unknown): FormDefinition {
  const result = validateDefinition(input);
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

const definition = definitionOf(flowDefinition);

/** JSON の文字列の印字データを検証する。__proto__ を自分のキーとして持たせるため、JSON.parse を通す。 */
function summaryOf(json: string): string[] {
  return validateRecords(definition, JSON.parse(json)).issues.map(
    (issue) => `${issue.code} ${issue.path}`,
  );
}

/** 同じ印字データの、キー 1abc を __proto__ にしたもの。 */
function both(json: string): [string[], string[]] {
  return [summaryOf(json), summaryOf(json.replaceAll('1abc', '__proto__'))];
}

describe('印字データのキー __proto__', () => {
  it.each([
    ['values の項目', '{"values":{"title":"A","1abc":"x"}}', 'data.unknown_field /values/1abc'],
    ['一覧', '{"lists":{"1abc":[]}}', 'data.unknown_list /lists/1abc'],
    [
      '一覧の行の項目',
      '{"lists":{"lines":[{"name":"A","1abc":1}]}}',
      'data.unknown_field /lists/lines/0/1abc',
    ],
    ['値の形の誤り', '{"values":{"1abc":{"a":1}}}', 'data.invalid /values/1abc'],
    ['一覧の形の誤り', '{"lists":{"1abc":"x"}}', 'data.invalid /lists/1abc'],
    [
      '一覧の行の値の形の誤り',
      '{"lists":{"lines":[{"1abc":[1]}]}}',
      'data.invalid /lists/lines/0/1abc',
    ],
  ])('%s は、1abc と同じ結果になる', (_name, json, expected) => {
    const [plain, proto] = both(json);
    expect(plain).toEqual([expected]);
    expect(proto).toEqual([expected.replace('1abc', '__proto__')]);
  });

  it('仕様にない一覧 __proto__ の行も、値の形を確かめる', () => {
    expect(summaryOf('{"lists":{"__proto__":[{"__proto__":{"a":1}}]}}')).toEqual([
      'data.invalid /lists/__proto__/0/__proto__',
    ]);
  });

  it('検証した印字データは、元のオブジェクトの prototype を変えない', () => {
    const result = validateRecords(
      definition,
      JSON.parse('{"values":{"__proto__":null},"lists":{"__proto__":[]}}'),
    );
    expect(result.ok).toBe(true);
    if (!result.ok) return;
    const [record] = result.value;
    expect(Object.getPrototypeOf(record?.values)).toBe(Object.prototype);
    expect(Object.getPrototypeOf(record?.lists)).toBe(Object.prototype);
  });
});
