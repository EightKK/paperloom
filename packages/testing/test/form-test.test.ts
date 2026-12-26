import { readFile } from 'node:fs/promises';
import { describe, expect, it } from 'vitest';
import { buildChangePlanJsonSchema, buildFormTestJsonSchema, parseFormTest } from '../src/index.js';

const valid = {
  testVersion: 1,
  name: '見本',
  form: 'sample',
  version: 1,
  dataset: 'standard',
  assertions: [{ id: 'title', text: '甲' }],
};
const withAssertion = (assertion: unknown) => ({ ...valid, assertions: [assertion] });

describe('期待値ファイルの形', () => {
  it('正しい形を受け付ける', () => {
    expect(parseFormTest(valid)).toEqual({ ok: true, value: valid });
  });

  it.each<[string, unknown]>([
    ['対象がない', { text: '甲' }],
    ['id と path の両方', { id: 'a', path: '/body', text: '甲' }],
    ['part だけ', { path: '/body', part: '/columns/0', text: '甲' }],
    ['確かめる項目がない', { id: 'title', page: 1 }],
    ['書き間違えた項目', { id: 'title', txet: '甲' }],
    ['toleranceMm だけ', { id: 'title', text: '甲', toleranceMm: 1 }],
    ['非表示なのに文字', { id: 'title', visible: false, text: '甲' }],
  ])('誤りを場所付きで返す：%s', (_name, assertion) => {
    const result = parseFormTest(withAssertion(assertion));
    expect(result.ok ? [] : result.problems.map(({ path }) => path)).toContain('/assertions/0');
  });

  it('確かめることが1つもないファイルを受け付けない', () => {
    expect(parseFormTest({ ...valid, assertions: [] })).toMatchObject({ ok: false });
  });
});

describe.each([
  ['form-test.schema.json', buildFormTestJsonSchema()],
  ['change-plan.schema.json', buildChangePlanJsonSchema()],
])('schema/%s', (name, schema) => {
  it('最新である（npm run schema で再生成）', async () => {
    const url = new URL(`../../../schema/${name}`, import.meta.url);
    expect(JSON.parse(await readFile(url, 'utf8'))).toEqual(schema);
  });

  it('すべての項目に説明がある', () => {
    expect(undescribedOf(schema)).toEqual([]);
  });
});

/** JSON Schema の中の、description のない項目の名前。 */
function undescribedOf(node: unknown): string[] {
  if (typeof node !== 'object' || node === null) return [];
  const { properties = {} } = node as { properties?: Record<string, { description?: string }> };
  const own = Object.keys(properties).filter((name) => !properties[name]?.description);
  return [...own, ...Object.values(node).flatMap(undescribedOf)];
}
