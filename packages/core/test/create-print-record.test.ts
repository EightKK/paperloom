import { describe, expect, it, vi } from 'vitest';
import { canonicalJson, createPrintRecord } from '../src/index.js';

describe('createPrintRecord', () => {
  it('帳票の版と、データのハッシュを記録する', async () => {
    const record = await createPrintRecord(
      { id: 'itemLabel', version: 3 },
      [{ values: { a: 1 } }],
      new Date('2026-12-04T00:00:00Z'),
    );
    expect(record).toMatchObject({
      formId: 'itemLabel',
      formVersion: 3,
      recordCount: 1,
      requestedAt: '2026-12-04T00:00:00.000Z',
    });
    expect(record.dataSha256).toMatch(/^[0-9a-f]{64}$/);
  });

  it('キーの順序が違っても同じハッシュになる', async () => {
    const definition = { id: 'x', version: 1 };
    const first = await createPrintRecord(definition, [{ values: { a: 1, b: 2 } }]);
    const second = await createPrintRecord(definition, [{ values: { b: 2, a: 1 } }]);
    expect(first.dataSha256).toBe(second.dataSha256);
  });

  it('canonicalJson はキーを並べ替え、配列の順序は保つ', () => {
    expect(canonicalJson({ b: [2, 1], a: { d: 1, c: 2 } })).toBe('{"a":{"c":2,"d":1},"b":[2,1]}');
  });

  it('ハッシュを計算できない環境（https でも localhost でもない画面）では、理由の分かる例外にする', async () => {
    vi.stubGlobal('crypto', {});
    try {
      await expect(createPrintRecord({ id: 'itemLabel', version: 1 }, [])).rejects.toThrow('https');
    } finally {
      vi.unstubAllGlobals();
    }
  });
});
