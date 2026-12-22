import { readdir, readFile } from 'node:fs/promises';
import { describe, expect, it } from 'vitest';
import {
  checkDefinitionMatchesCatalog,
  resolveDefinition,
  validateCatalog,
  validateRecords,
  type FormDefinition,
  type ValidationResult,
} from '@paperloom/core';

/**
 * 帳票のサンプル（samples）の帳票定義と印字データが、すべて問題なく検証を通ることを確かめる（開発標準 8章）。
 * カタログの版ごとに、validate --catalog と同じこと（定義の検証、定義の id・版とカタログの一致、
 * その帳票のすべての印字データの検証）を、core の同じ関数で確かめる。
 */

const SAMPLES = new URL('../../samples/', import.meta.url);

async function readJson(path: string): Promise<unknown> {
  return JSON.parse(await readFile(new URL(path, SAMPLES), 'utf8'));
}

/** 帳票定義を読み込む。派生定義の extends は、派生定義のファイルからの相対パス。 */
async function loadDefinition(file: string): Promise<ValidationResult<FormDefinition>> {
  return resolveDefinition(await readJson(file), (reference) =>
    readJson(new URL(reference, new URL(file, SAMPLES)).href),
  );
}

const catalogResult = validateCatalog(await readJson('catalog.json'));
if (!catalogResult.ok) throw new Error(JSON.stringify(catalogResult.issues));
const catalog = catalogResult.value;
const previews = await readdir(new URL('previews/', SAMPLES));

/** カタログに書いたすべての版。path は、validate --catalog が誤りを指す場所（カタログの中のファイル名）。 */
const versions = catalog.forms.flatMap((form, formIndex) =>
  form.versions.map((entry, versionIndex) => ({
    name: `${form.id} 第${entry.version}版`,
    form,
    entry,
    path: `/forms/${formIndex}/versions/${versionIndex}/file`,
  })),
);

describe('カタログの帳票', () => {
  it.each(versions)(
    '$name は問題がなく、カタログの記載と一致し、印字データを検証できる',
    async ({ form, entry, path }) => {
      const definition = await loadDefinition(entry.file);
      expect(definition.issues).toEqual([]);
      // 検証で止まった定義は、上の期待で失敗している。
      if (!definition.ok) return;
      expect(checkDefinitionMatchesCatalog(form, entry, definition.value, path)).toEqual([]);
      for (const dataset of form.datasets ?? []) {
        const records = validateRecords(definition.value, await readJson(dataset.file));
        expect(records.issues, dataset.file).toEqual([]);
      }
    },
  );

  it.each(catalog.forms.map((form) => form.id))('%s の見本の画像がある', (id) => {
    expect(previews).toContain(`${id}.png`);
  });
});

/**
 * 得意先別ラベル（samples/labels）。どのラベルを使うかは作例のサーバの割り当てのマスタで決まるので、
 * 一覧（catalog.json）には載せていない。印字データも作例ではサーバが組み立てるので、試し刷りのデータ
 * （data/labels）は、サーバの見本のデータ（SampleBusinessData）から作ってある。
 */
const labelFiles = (await readdir(new URL('labels/', SAMPLES))).filter((name) =>
  name.endsWith('.json'),
);

describe('得意先別ラベル', () => {
  it('帳票定義がある', () => {
    expect(labelFiles.length).toBeGreaterThan(0);
  });

  it.each(labelFiles)('%s は問題がなく、試し刷りのデータと見本の画像がある', async (file) => {
    const name = file.replace(/-v\d+\.json$/, '');
    const definition = await loadDefinition(`labels/${file}`);
    expect(definition.issues).toEqual([]);
    if (!definition.ok) return;
    const records = validateRecords(definition.value, await readJson(`data/labels/${name}.json`));
    expect(records.issues).toEqual([]);
    expect(previews).toContain(`${name}.png`);
  });
});
