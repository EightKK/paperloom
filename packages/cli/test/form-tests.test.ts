import { mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { loadFormTests } from '../src/lib/form-tests.mjs';

/** form-test が期待値ファイルを読むところ。書き間違いで、確かめないまま成功にしないことを確かめる。 */
const SAMPLES = fileURLToPath(new URL('../../../samples/', import.meta.url));
const CATALOG = join(SAMPLES, 'catalog.json');
const TESTS = join(SAMPLES, 'tests');
let directory = '';

beforeAll(async () => {
  directory = await mkdtemp(join(tmpdir(), 'form-tests-'));
});
afterAll(() => rm(directory, { recursive: true, force: true }));

const namesOf = async (only: string[]) =>
  (await loadFormTests(TESTS, CATALOG, only)).map(({ name }) => name);

describe('loadFormTests', () => {
  it('作例の期待値ファイルをすべて読み、名前か帳票の id で絞る', async () => {
    expect(await namesOf([])).toEqual(['item-label-v2-batch', 'sales-ledger-v1']);
    expect(await namesOf(['salesLedger'])).toEqual(['sales-ledger-v1']);
    expect(await namesOf(['item-label-v2-batch'])).toEqual(['item-label-v2-batch']);
  });

  it('合うもののない指定は失敗にする', async () => {
    await expect(namesOf(['salesLedgr'])).rejects.toThrow('salesLedgr');
  });

  it('期待値ファイルが1つもなければ失敗にする', async () => {
    await expect(loadFormTests(directory, CATALOG, [])).rejects.toThrow(
      '期待値ファイルがありません',
    );
  });

  it('帳票の一覧にない版は失敗にする', async () => {
    const test = {
      testVersion: 1,
      name: '見本',
      form: 'itemLabel',
      version: 99,
      dataset: 'batch',
      assertions: [{ id: 'tagQr', count: 3 }],
    };
    await writeFile(join(directory, 'a.json'), JSON.stringify(test));
    await expect(loadFormTests(directory, CATALOG, [])).rejects.toThrow('itemLabel v99');
  });
});
