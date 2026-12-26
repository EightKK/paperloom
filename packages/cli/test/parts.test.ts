import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it, vi } from 'vitest';
import { main } from '../src/main.mjs';
import { createProject, runCli, writeJson } from './project.js';

const address = (version: number) => ({
  ...{ formatVersion: 1, kind: 'part', id: 'address', version, title: '住所欄' },
  fields: { name: { type: 'string' } },
  body: { type: 'box', widthMm: 40, heightMm: 10, children: [] },
});

const formUsing = (id: string, version: number, ...partVersions: number[]) => ({
  ...{ formatVersion: 1, id, version, title: `${id}の納品書` },
  paper: { widthMm: 100, heightMm: 50, marginMm: 0 },
  pagination: { mode: 'single' },
  inputs: { values: { name: { type: 'string' } } },
  body: {
    type: 'box',
    children: partVersions.map((partVersion, index) => ({
      ...{ type: 'part', id: `to${index}`, file: `./parts/address-v${partVersion}.json` },
      ...{ version: partVersion, fields: { name: 'name' }, xMm: 0, yMm: index * 10 },
    })),
  },
});

/** A社は第1版を2か所、A社の新しい版（未公開）は第2版、B社は第1版、英語版は A社の派生定義。 */
function createPartsProject(): string {
  const directory = createProject();
  mkdirSync(join(directory, 'forms/parts'));
  writeJson(directory, 'forms/parts/address-v1.json', address(1));
  writeJson(directory, 'forms/parts/address-v2.json', address(2));
  writeJson(directory, 'forms/a-v1.json', formUsing('a', 1, 1, 1));
  writeJson(directory, 'forms/a-v2.json', formUsing('a', 2, 2));
  writeJson(directory, 'forms/b-v1.json', formUsing('b', 1, 1));
  const english = { formatVersion: 1, id: 'aEn', version: 1, title: 'A', extends: './a-v1.json' };
  writeJson(directory, 'forms/a-en-v1.json', english);
  const formOf = (id: string, ...files: string[]) => ({
    ...{ id, title: id, publishedVersion: 1 },
    versions: files.map((file, index) => ({ version: index + 1, file })),
  });
  writeJson(directory, 'forms/catalog.json', {
    forms: [
      formOf('a', 'a-v1.json', 'a-v2.json'),
      formOf('b', 'b-v1.json'),
      formOf('aEn', 'a-en-v1.json'),
    ],
  });
  return directory;
}

describe('paperloom parts', () => {
  it('共通部品の版ごとに、使っているすべての帳票の版と場所を出す', async () => {
    createPartsProject();
    const { exitCode, json } = await runCli('parts');
    expect(exitCode).toBe(0);
    const summary = json['parts'].map(({ file, version, forms }: any) => [
      file,
      version,
      forms.map((form: any) => [form.file, form.isPublished, form.base, form.places.length]),
    ]);
    expect(summary).toEqual([
      [
        'parts/address-v1.json',
        1,
        [
          ['a-v1.json', true, undefined, 2],
          ['b-v1.json', true, undefined, 1],
          ['a-en-v1.json', true, './a-v1.json', 2],
        ],
      ],
      ['parts/address-v2.json', 2, [['a-v2.json', false, undefined, 1]]],
    ]);
  });

  it('--part で、id かファイルを指定した共通部品だけを出す', async () => {
    createPartsProject();
    const byFile = await runCli('parts', '--part', 'parts/address-v2.json');
    expect(byFile.json['parts'].map(({ version }: any) => version)).toEqual([2]);
    const byId = await runCli('parts', '--part', 'address');
    expect(byId.json['parts']).toHaveLength(2);
  });

  it('どの帳票も使っていない共通部品の指定は、影響なしと見誤らないよう 2 にする', async () => {
    createPartsProject();
    const { exitCode, json } = await runCli('parts', '--part', 'adress');
    expect(exitCode).toBe(2);
    expect(json['error']).toContain('使っている共通部品の id：address');
  });

  it('誤りのある帳票定義は、一覧から漏れることを知らせて 1 にする', async () => {
    const directory = createPartsProject();
    writeJson(directory, 'forms/b-v1.json', formUsing('b', 1, 3));
    const { exitCode, json, messages } = await runCli('parts');
    expect(exitCode).toBe(1);
    expect(json['unreadable']).toMatchObject([{ id: 'b', version: 1, file: 'b-v1.json' }]);
    expect(messages).toContain('使っている共通部品が分かりません');
  });

  it('画面には、公開中かどうか、派生定義、使う場所を出す', async () => {
    createPartsProject();
    const log = vi.spyOn(console, 'log').mockImplementation(() => undefined);
    expect(await main(['parts'])).toBe(0);
    expect(log.mock.calls.map(([line]) => line)).toEqual([
      '共通部品 address 第1版「住所欄」：parts/address-v1.json（3 件の帳票定義で使用）',
      '  a 第1版「a」（公開中）　使う場所：to0、to1',
      '  b 第1版「b」（公開中）　使う場所：to0',
      '  aEn 第1版「aEn」（公開中、./a-v1.json の派生定義）　使う場所：to0、to1',
      '共通部品 address 第2版「住所欄」：parts/address-v2.json（1 件の帳票定義で使用）',
      '  a 第2版「a」（公開中ではない）　使う場所：to0',
    ]);
  });
});
