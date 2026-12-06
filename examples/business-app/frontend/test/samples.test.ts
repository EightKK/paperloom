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
 * 帳票の置き場（forms）の帳票定義と印字データが、すべて問題なく検証を通ることを確かめる（開発標準 8章）。
 * カタログの版ごとに、validate --catalog と同じこと（定義の検証、定義の id・版とカタログの一致、
 * その帳票のすべての印字データの検証）を、core の同じ関数で確かめる。
 */

const formsDirectory = new URL('../../forms/', import.meta.url);

async function readJson(path: string): Promise<unknown> {
  return JSON.parse(await readFile(new URL(path, formsDirectory), 'utf8'));
}

/** 帳票定義を読み込む。派生定義の extends は、派生定義のファイルからの相対パス。 */
async function loadDefinition(file: string): Promise<ValidationResult<FormDefinition>> {
  return resolveDefinition(await readJson(file), (reference) =>
    readJson(new URL(reference, new URL(file, formsDirectory)).href),
  );
}

const catalogResult = validateCatalog(await readJson('catalog.json'));
if (!catalogResult.ok) throw new Error(JSON.stringify(catalogResult.issues));
const catalog = catalogResult.value;

/** カタログに書いたすべての版。path は、validate --catalog が誤りを指す場所（カタログの中のファイル名）。 */
const versions = catalog.forms.flatMap((form, formIndex) =>
  form.versions.map((entry, versionIndex) => ({
    name: `${form.id} 第${entry.version}版`,
    form,
    entry,
    path: `/forms/${formIndex}/versions/${versionIndex}/file`,
  })),
);

describe('サンプル', () => {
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
});

/**
 * 得意先ラベルの帳票定義（forms/labels）。どのラベルを使うかは割り当てのマスタで決まり、印字データはサーバが
 * 作るので、一覧（catalog.json）には載せていない。帳票定義だけを確かめる（印字データの確認は backend のテスト）。
 */
const labelFiles = (await readdir(new URL('labels/', formsDirectory))).filter((name) =>
  name.endsWith('.json'),
);

describe('得意先ラベルの帳票定義', () => {
  it.each(labelFiles)('labels/%s は問題がない', async (name) => {
    const definition = await loadDefinition(`labels/${name}`);
    expect(definition.issues).toEqual([]);
    expect(definition.ok).toBe(true);
  });
});
