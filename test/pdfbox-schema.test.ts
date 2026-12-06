import { readFile } from 'node:fs/promises';
import { describe, expect, it } from 'vitest';

/**
 * Java のライブラリ（packages/pdfbox）が検証に使う JSON Schema が、core から生成したもの（schema/）と同じであることを
 * 確かめる。違うと、画面とサーバで検証の結果が変わる。直すときは npm run schema を実行する。
 */
const SCHEMAS = [
  'form-definition.schema.json',
  'form-variant.schema.json',
  'form-data.schema.json',
];

describe('Java のライブラリの JSON Schema', () => {
  it.each(SCHEMAS)('%s は schema/ と同じ', async (name) => {
    const generated = await readFile(new URL(`../schema/${name}`, import.meta.url), 'utf8');
    const copied = await readFile(
      new URL(
        `../packages/pdfbox/src/main/resources/dev/paperloom/pdf/validation/${name}`,
        import.meta.url,
      ),
      'utf8',
    );
    expect(copied).toBe(generated);
  });
});
