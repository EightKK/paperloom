import { readFileSync } from 'node:fs';
import type { Inputs } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { loadPreview } from '../src/forms/load-preview.js';
import { buildSampleRecords, SAMPLE_ROW_COUNT } from '../src/forms/sample-data.js';
import type { FileSource } from '../src/sources/file-source.js';

/** 作例の帳票の置き場を、置き場からの相対パスで読む読み先。 */
function exampleSource(overrides: Readonly<Record<string, unknown>> = {}): FileSource {
  const base = new URL('../../../samples/', import.meta.url);
  return {
    name: 'examples',
    isLive: false,
    files: [],
    readJson: async (path) =>
      path in overrides ? overrides[path] : JSON.parse(readFileSync(new URL(path, base), 'utf8')),
    assetUrl: () => undefined,
    dispose: () => undefined,
  };
}

const inputs: Inputs = {
  values: {
    deliveryNo: { type: 'string', label: '納品番号' },
    code: { type: 'string' },
    quantity: { type: 'number' },
    issued: { type: 'date' },
  },
  lists: { lines: { fields: { name: { type: 'string', label: '品名' } } } },
};
const today = new Date(2026, 11, 5);

describe('buildSampleRecords', () => {
  it('文字の項目に項目名（なければキー）を、一覧には行番号を付けた値を入れる', () => {
    const [record] = buildSampleRecords(inputs, 'label', today);
    expect(record?.values).toEqual({
      deliveryNo: '納品番号',
      code: 'code',
      quantity: 1234567,
      issued: '2026-12-05',
    });
    expect(record?.lists?.['lines']).toHaveLength(SAMPLE_ROW_COUNT);
    expect(record?.lists?.['lines']?.[1]).toEqual({ name: '品名2' });
  });

  it('日時・時刻の項目には、今の日付と時と分を入れる', () => {
    const now = new Date(2026, 11, 5, 9, 7, 30);
    const times: Inputs = {
      values: { printedAt: { type: 'datetime' }, startsAt: { type: 'time' } },
    };
    for (const style of ['label', 'long'] as const) {
      const [record] = buildSampleRecords(times, style, now);
      expect(record?.values).toEqual({ printedAt: '2026-12-05T09:07', startsAt: '09:07' });
    }
  });

  it('long では文字の項目を長い文字にする', () => {
    const [record] = buildSampleRecords(inputs, 'long', today);
    expect(record?.values?.['deliveryNo']).toBe('納品番号'.repeat(10));
  });

  // 以前は inputs の上限を見ておらず、印字データとしては受け付けない長さ・値・行数で描いていたので、
  // 実際には起きないはみ出しを見せていた。
  const limited: Inputs = {
    values: {
      code: { type: 'string', label: '得意先コード', maxLength: 4 },
      memo: { type: 'string', label: '備考', maxLength: 60 },
      quantity: { type: 'number', min: 0, max: 999 },
      discount: { type: 'number', min: -50, max: -1 },
    },
    lists: {
      lines: { maxRows: 2, fields: { name: { type: 'string', label: '品名', maxLength: 3 } } },
    },
  };

  it.each(['label', 'long'] as const)('%s でも、文字数・値・行数の上限を超えない', (style) => {
    const [record] = buildSampleRecords(limited, style, today);
    expect(String(record?.values?.['code']).length).toBeLessThanOrEqual(4);
    expect(record?.values?.['quantity']).toBeLessThanOrEqual(999);
    expect(record?.values?.['quantity']).toBeGreaterThanOrEqual(0);
    expect(record?.values?.['discount']).toBeLessThanOrEqual(-1);
    expect(record?.values?.['discount']).toBeGreaterThanOrEqual(-50);
    expect(record?.lists?.['lines']).toHaveLength(2);
    for (const row of record?.lists?.['lines'] ?? []) {
      expect(String(row['name']).length).toBeLessThanOrEqual(3);
    }
  });

  it('long では、上限があればその長さ・値いっぱいにする（いちばん厳しい見え方）', () => {
    const [record] = buildSampleRecords(limited, 'long', today);
    expect(record?.values?.['code']).toBe('得意先コ');
    expect(String(record?.values?.['memo'])).toHaveLength(60);
    expect(record?.values?.['quantity']).toBe(999);
  });
});

describe('loadPreview の試験データ', () => {
  const LABELS = 'definitions/address-labels-v1.json';
  const BASE = 'data/address-labels.json';

  it('途中の面から始める試験データでは、飛ばす面の数も渡す', async () => {
    const source = exampleSource();
    const { cases } = await loadPreview(source, LABELS, { kind: 'sample', style: 'label' }, BASE);
    const skipped = cases.find(({ labelSkip }) => labelSkip > 0);
    const result = await loadPreview(source, LABELS, { kind: 'case', id: skipped!.id }, BASE);
    expect(result.labelSkip).toBe(skipped?.labelSkip);
    expect(result.records).toEqual(skipped?.records);
    expect(result.note).toBeUndefined();
  });

  it.each([
    ['値の誤り', { values: { unknownKey: 1 } }],
    ['形の誤り', { lists: 5 }],
  ])('基のデータに%sがあれば、試験データを作らず、理由を知らせて帳票は描く', async (_, data) => {
    const source = exampleSource({ [BASE]: data });
    const result = await loadPreview(source, LABELS, { kind: 'case', id: 'empty' }, BASE);
    expect(result.cases).toEqual([]);
    expect(result.casesNote).toContain(BASE);
    expect(result.definition).toBeDefined();
    expect(result.note).toContain('見本データ');
  });
});

describe('loadPreview', () => {
  it('帳票定義と印字データのファイルを読み、検証して組み合わせる', async () => {
    const result = await loadPreview(exampleSource(), 'definitions/item-label-v2.json', {
      kind: 'file',
      path: 'data/item-label-batch.json',
    });
    expect(result.definition?.id).toBe('itemLabel');
    expect(result.records).toHaveLength(3);
    expect(result.definitionIssues).toEqual([]);
    expect(result.note).toBeUndefined();
  });

  it('派生定義は、基の定義をファイルからの相対パスで読んで重ねる', async () => {
    const result = await loadPreview(
      exampleSource(),
      'definitions/inspection-certificate-en-v1.json',
      { kind: 'sample', style: 'label' },
    );
    expect(result.definition?.id).toBe('inspectionCertificateEn');
    expect(result.definition?.body).toBeDefined();
  });

  it('印字データに誤りがあれば、見本データで描いて誤りを知らせる', async () => {
    const source = exampleSource({ 'data/broken.json': { values: { quantity: 'many' } } });
    const result = await loadPreview(source, 'definitions/item-label-v2.json', {
      kind: 'file',
      path: 'data/broken.json',
    });
    expect(result.definition).toBeDefined();
    expect(result.dataIssues.some((issue) => issue.severity === 'error')).toBe(true);
    expect(result.records).toHaveLength(1);
    expect(result.note).toContain('見本データ');
  });

  it('帳票定義に誤りがあれば、描かずに検証結果を返す', async () => {
    const source = exampleSource({ 'broken.json': { formatVersion: 1, body: {} } });
    const result = await loadPreview(source, 'broken.json', { kind: 'sample', style: 'label' });
    expect(result.definition).toBeUndefined();
    expect(result.definitionIssues.length).toBeGreaterThan(0);
  });
});
