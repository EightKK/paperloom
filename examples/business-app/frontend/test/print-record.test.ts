import { afterEach, describe, expect, it, vi } from 'vitest';
import { tryCreatePrintRecord } from '../src/samples/print-record.js';

/**
 * 発行の記録（例）。印字データのハッシュは、https か localhost で開いた画面でしか計算できない。
 * 別の PC から http://（IP アドレス）で開いた画面でも印刷を続けられるよう、例外にしないことを確かめる。
 */
const DEFINITION = { id: 'itemLabel', version: 2 };
const RECORDS = [{ values: { itemCode: 'A-1' } }];

afterEach(() => vi.unstubAllGlobals());

describe('発行の記録', () => {
  it('記録を作れたら、記録を返す', async () => {
    const { record, error } = await tryCreatePrintRecord(DEFINITION, RECORDS);
    expect(record).toMatchObject({ formId: 'itemLabel', formVersion: 2, recordCount: 1 });
    expect(error).toBe('');
  });

  it('ハッシュを計算できない画面では、例外にせず理由を返す', async () => {
    vi.stubGlobal('crypto', {});
    const { record, error } = await tryCreatePrintRecord(DEFINITION, RECORDS);
    expect(record).toBeUndefined();
    expect(error).toContain('https');
  });
});
