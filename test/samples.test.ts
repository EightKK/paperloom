import { readdir, readFile } from 'node:fs/promises';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { validateCatalog, validateDefinition, validateRecords } from '@paperloom/core';

/**
 * samples/ は、作例（examples/business-app/forms）にある帳票の写しを、利用者が取り出しやすいようにまとめたもの。
 * 写しが元とずれると、見本の画像や作例の画面と違う帳票を配ることになるため、元と同じ中身であることを確かめる。
 * 帳票を直すときは作例の側を直し、samples/ へ写し直す。
 */
const ROOT = fileURLToPath(new URL('..', import.meta.url));
const SAMPLES = join(ROOT, 'samples');
const FORMS = join(ROOT, 'examples/business-app/forms');
/** 作例から写したもの。previews（見本の画像）・catalog.json・README.md は samples/ だけにある。 */
const COPIED_FOLDERS = ['definitions', 'data', 'images'];

async function listFiles(folder: string): Promise<string[]> {
  const entries = await readdir(folder, { withFileTypes: true, recursive: true });
  return entries
    .filter((entry) => entry.isFile())
    .map((entry) => relative(SAMPLES, join(entry.parentPath, entry.name)));
}

async function readJson(path: string): Promise<unknown> {
  return JSON.parse(await readFile(path, 'utf8'));
}

describe('samples', async () => {
  const copied = (
    await Promise.all(COPIED_FOLDERS.map((folder) => listFiles(join(SAMPLES, folder))))
  ).flat();
  const catalog = validateCatalog(await readJson(join(SAMPLES, 'catalog.json')));

  it.each(copied)('%s は作例の同じファイルと同じ中身', async (file) => {
    const [sample, original] = await Promise.all([
      readFile(join(SAMPLES, file)),
      readFile(join(FORMS, file)),
    ]);
    expect(sample.equals(original)).toBe(true);
  });

  it('カタログが正しく、作例のカタログと同じ見出しを使う', async () => {
    expect(catalog.ok).toBe(true);
    if (!catalog.ok) return;
    const original = validateCatalog(await readJson(join(FORMS, 'catalog.json')));
    if (!original.ok) throw new Error('作例のカタログが正しくない');
    for (const form of catalog.value.forms) {
      expect(original.value.forms.find((entry) => entry.id === form.id)).toEqual(form);
    }
  });

  it('カタログの帳票定義と印字データに問題がなく、見本の画像がある', async () => {
    if (!catalog.ok) throw new Error('カタログが正しくない');
    for (const form of catalog.value.forms) {
      for (const version of form.versions) {
        const definition = validateDefinition(await readJson(join(SAMPLES, version.file)));
        expect(definition.ok ? [] : definition.issues).toEqual([]);
        if (!definition.ok) continue;
        for (const dataset of form.datasets ?? []) {
          const records = validateRecords(
            definition.value,
            await readJson(join(SAMPLES, dataset.file)),
          );
          expect(records.ok ? [] : records.issues).toEqual([]);
        }
      }
      await expect(readFile(join(SAMPLES, 'previews', `${form.id}.png`))).resolves.toBeTruthy();
    }
  });
});
