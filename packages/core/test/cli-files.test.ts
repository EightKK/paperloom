import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterAll, describe, expect, it } from 'vitest';
import { readFormDataFile } from '../src/cli/read-json.js';
import { validateCatalogFiles } from '../src/cli/validate-catalog-files.js';
import { writeOutputFile } from '../src/cli/write-output.js';

/**
 * コマンド（sample-data・generate-types）のファイルの読み書き。読めない・書けないときは、例外の代わりに
 * 理由を返し、コマンドはそれを知らせて終わる（生の例外とスタックトレースを出さない）。
 */
const directory = mkdtempSync(join(tmpdir(), 'paperloom-cli-files-'));
afterAll(() => rmSync(directory, { recursive: true, force: true }));

describe('writeOutputFile', () => {
  it('書けたら undefined を返す', async () => {
    const file = join(directory, 'out.json');
    expect(await writeOutputFile(file, '{}\n')).toBeUndefined();
    expect(readFileSync(file, 'utf8')).toBe('{}\n');
  });

  it('ないフォルダの中には書けないので、ファイルの名前を含む理由を返す', async () => {
    const file = join(directory, 'missing', 'out.json');
    const problem = await writeOutputFile(file, '{}\n');
    expect(problem).toContain(file);
    expect(problem).toContain('フォルダ');
  });
});

describe('readFormDataFile（sample-data の基の印字データ）', () => {
  function write(name: string, text: string): string {
    const file = join(directory, name);
    writeFileSync(file, text);
    return file;
  }

  it('1件の印字データか、その配列の最初の1件を返す', async () => {
    const one = write('one.json', '{ "values": { "code": "A" } }');
    const many = write('many.json', '[{ "values": { "code": "B" } }, { "values": {} }]');
    expect(await readFormDataFile(one)).toEqual({ ok: true, value: { values: { code: 'A' } } });
    expect(await readFormDataFile(many)).toEqual({ ok: true, value: { values: { code: 'B' } } });
  });

  it('ないファイルは、黙って無視せずに理由を返す', async () => {
    const result = await readFormDataFile(join(directory, 'missing.json'));
    expect(result.ok).toBe(false);
    expect(result.ok ? '' : result.message).toContain('missing.json');
  });

  it.each([
    ['数', '5'],
    ['空の配列', '[]'],
    ['null', 'null'],
    ['JSON でない', '{ values'],
    ['項目名の書き誤り', '{ "valeus": { "code": "X" } }'],
    ['values が文字列', '{ "values": "abc" }'],
    ['一覧の行が null', '{ "lists": { "lines": [null] } }'],
  ])('印字データの形でない（%s）ときは、理由を返す', async (_, text) => {
    const result = await readFormDataFile(write('bad.json', text));
    expect(result.ok).toBe(false);
  });

  it('形の誤りは、場所と一緒に知らせる', async () => {
    const result = await readFormDataFile(write('bad.json', '[{ "lists": { "lines": [null] } }]'));
    expect(result.ok ? '' : result.message).toContain('/0/lists/lines/0');
  });
});

describe('validateCatalogFiles', () => {
  it('どの版の定義にもエラーがあるときは、印字データを検証していないことを知らせる', async () => {
    const catalog = {
      forms: [
        {
          id: 'label',
          title: 'ラベル',
          publishedVersion: 1,
          versions: [{ version: 1, file: 'broken.json' }],
          datasets: [{ id: 'basic', name: '基本', file: 'basic.json' }],
        },
      ],
    };
    const file = join(directory, 'catalog.json');
    writeFileSync(file, JSON.stringify(catalog));
    writeFileSync(join(directory, 'broken.json'), '{}');
    writeFileSync(join(directory, 'basic.json'), '{ "values": {} }');
    const report = (await validateCatalogFiles(file)).find((item) =>
      item.file.endsWith('basic.json'),
    );
    expect(report?.issues).toEqual([]);
    expect(report?.skipped).toContain('検証していません');
  });
});
