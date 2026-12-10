import { readdir, readFile } from 'node:fs/promises';
import { basename, join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { resolveDefinition, validateCatalog, validateRecords } from '@paperloom/core';

/**
 * samples/ は、作例（examples/business-app/forms）にあるすべての帳票の写しを、利用者が取り出しやすいようにまとめたもの。
 * 写しが元とずれると、見本の画像や作例の画面と違う帳票を配ることになるため、元と同じ中身であることを確かめる。
 * 帳票を直すときは作例の側を直し、samples/ へ写し直す。
 */
const ROOT = fileURLToPath(new URL('..', import.meta.url));
const SAMPLES = join(ROOT, 'samples');
const FORMS = join(ROOT, 'examples/business-app/forms');
/** 作例から写したフォルダ。 */
const COPIED_FOLDERS = ['definitions', 'data', 'images', 'labels'];
/**
 * 得意先別ラベルの試し刷りのデータ。作例ではサーバが出荷のデータから組み立てるため元のファイルがなく、
 * サーバの見本のデータ（SampleBusinessData）から samples/ だけに作った。
 */
const LABEL_DATA = 'data/labels';

/** フォルダの中のファイルを、起点（root）からの相対パスで返す。区切りは / にそろえる。 */
async function listFiles(root: string, folder: string): Promise<string[]> {
  const entries = await readdir(join(root, folder), { withFileTypes: true, recursive: true });
  return entries
    .filter((entry) => entry.isFile())
    .map((entry) => relative(root, join(entry.parentPath, entry.name)).replaceAll('\\', '/'));
}

async function readJson(path: string): Promise<unknown> {
  return JSON.parse(await readFile(path, 'utf8'));
}

/** $schema の相対パスは置き場所で変わるので、比べる前にそろえる。 */
function withoutSchemaPath(text: string): string {
  return text.replace(/"\$schema": "(?:\.\.\/)+schema\//, '"$schema": "schema/');
}

describe('samples', async () => {
  const listAll = async (root: string) =>
    (await Promise.all(COPIED_FOLDERS.map((folder) => listFiles(root, folder)))).flat().sort();
  const copied = (await listAll(SAMPLES)).filter((file) => !file.startsWith(`${LABEL_DATA}/`));
  const originals = await listAll(FORMS);
  const catalog = validateCatalog(await readJson(join(SAMPLES, 'catalog.json')));

  it('作例のファイルをすべて写している', () => {
    expect(copied).toEqual(originals);
  });

  it.each(copied)('%s は作例の同じファイルと同じ中身', async (file) => {
    const [sample, original] = await Promise.all([
      readFile(join(SAMPLES, file)),
      readFile(join(FORMS, file)),
    ]);
    if (file.endsWith('.json')) {
      expect(withoutSchemaPath(sample.toString('utf8'))).toBe(
        withoutSchemaPath(original.toString('utf8')),
      );
    } else {
      expect(sample.equals(original)).toBe(true);
    }
  });

  it('カタログが作例のカタログと同じ', async () => {
    const original = validateCatalog(await readJson(join(FORMS, 'catalog.json')));
    expect(catalog.ok && original.ok).toBe(true);
    if (catalog.ok && original.ok) expect(catalog.value.forms).toEqual(original.value.forms);
  });

  it('カタログの帳票は、印字データに問題がなく、見本の画像がある', async () => {
    if (!catalog.ok) throw new Error('カタログが正しくない');
    const previews = await listFiles(SAMPLES, 'previews');
    for (const form of catalog.value.forms) {
      for (const version of form.versions) {
        const definition = await resolveDefinition(
          await readJson(join(SAMPLES, version.file)),
          async (path) => readJson(join(SAMPLES, 'definitions', path)),
        );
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
      expect(previews).toContain(`previews/${form.id}.png`);
    }
  });

  it('得意先別ラベルは、試し刷りのデータに問題がなく、見本の画像がある', async () => {
    const previews = await listFiles(SAMPLES, 'previews');
    const labels = await listFiles(SAMPLES, 'labels');
    expect(labels.length).toBeGreaterThan(0);
    for (const file of labels) {
      const name = basename(file).replace(/-v\d+\.json$/, '');
      const definition = await resolveDefinition(
        await readJson(join(SAMPLES, file)),
        async (path) => readJson(join(SAMPLES, 'labels', path)),
      );
      expect(definition.ok ? [] : definition.issues).toEqual([]);
      if (!definition.ok) continue;
      const records = validateRecords(
        definition.value,
        await readJson(join(SAMPLES, LABEL_DATA, `${name}.json`)),
      );
      expect(records.ok ? [] : records.issues).toEqual([]);
      expect(previews).toContain(`previews/${name}.png`);
    }
  });
});
