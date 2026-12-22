import { readFile } from 'node:fs/promises';
import { describe, expect, it } from 'vitest';
import {
  JAVA_SCHEMA_DIRECTORY,
  JAVA_SCHEMA_FILES,
  SCHEMA_DIRECTORY,
} from '../../scripts/lib/schema-files.mjs';

/**
 * Java のライブラリ（packages/pdfbox）が検証に使う JSON Schema が、core から生成したもの（schema/）と同じであることを
 * 確かめる。違うと、画面とサーバで検証の結果が変わる。直すときは npm run schema を実行する。
 * 写すファイルの一覧は、生成するスクリプト（scripts/generate/schema.mjs）と同じものを使う。
 */
describe('Java のライブラリの JSON Schema', () => {
  it('写すファイルがある', () => {
    expect(JAVA_SCHEMA_FILES).toContain('form-definition.schema.json');
  });

  it.each(JAVA_SCHEMA_FILES)('%s は schema/ と同じ', async (name) => {
    const generated = await readFile(new URL(name, SCHEMA_DIRECTORY), 'utf8');
    const copied = await readFile(new URL(name, JAVA_SCHEMA_DIRECTORY), 'utf8');
    expect(copied).toBe(generated);
  });
});
