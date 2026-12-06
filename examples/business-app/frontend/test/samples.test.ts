import { readdir, readFile } from 'node:fs/promises';
import { describe, expect, it } from 'vitest';
import { resolveDefinition, validateCatalog, validateRecords, type Issue } from '@paperloom/core';

/** 帳票の置き場（forms）の帳票定義と印字データが、すべて問題なく検証を通ることを確かめる（開発標準 8章）。 */

const formsDirectory = new URL('../../forms/', import.meta.url);

async function readJson(path: string): Promise<unknown> {
  return JSON.parse(await readFile(new URL(path, formsDirectory), 'utf8'));
}

const catalogResult = validateCatalog(await readJson('catalog.json'));
if (!catalogResult.ok) throw new Error(JSON.stringify(catalogResult.issues));
const catalog = catalogResult.value;

const pairs = catalog.forms.flatMap((form) =>
  form.versions.flatMap((version) =>
    (form.datasets ?? []).map(
      (dataset) =>
        [`${form.id} 第${version.version}版 × ${dataset.id}`, version.file, dataset.file] as const,
    ),
  ),
);

describe('サンプル', () => {
  it.each(pairs)('%s は問題がない', async (_name, definitionFile, dataFile) => {
    // 派生定義の extends は、派生定義のファイルからの相対パス。
    const definition = await resolveDefinition(await readJson(definitionFile), (reference) =>
      readJson(new URL(reference, new URL(definitionFile, formsDirectory)).href),
    );
    const issues: Issue[] = [...definition.issues];
    if (definition.ok) {
      issues.push(...validateRecords(definition.value, await readJson(dataFile)).issues);
    }
    expect(issues).toEqual([]);
  });

  it('帳票定義の id と版が、カタログの記載と一致する', async () => {
    for (const form of catalog.forms) {
      for (const entry of form.versions) {
        expect(await readJson(entry.file)).toMatchObject({ id: form.id, version: entry.version });
      }
    }
  });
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
    const file = `labels/${name}`;
    const definition = await resolveDefinition(await readJson(file), (reference) =>
      readJson(new URL(reference, new URL(file, formsDirectory)).href),
    );
    expect(definition.issues).toEqual([]);
    expect(definition.ok).toBe(true);
  });
});
