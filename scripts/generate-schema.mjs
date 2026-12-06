// core の zod スキーマから JSON Schema と項目一覧を生成する（ADR 0002）。
// 使い方：npm run schema（core をビルドしてから実行する）
import { mkdir, writeFile } from 'node:fs/promises';
import { buildDefinitionReference, buildJsonSchemas } from '@paperloom/core';

const schemaDirectory = new URL('../schema/', import.meta.url);
/**
 * Java のライブラリ（packages/pdfbox）の検証が使う写し。jar に入れて配るので、ライブラリの中にも置く。
 * 帳票の一覧（catalog）は Java では使わない。
 */
const javaSchemaDirectory = new URL(
  '../packages/pdfbox/src/main/resources/dev/paperloom/pdf/validation/',
  import.meta.url,
);
const JAVA_SCHEMAS = [
  'form-definition.schema.json',
  'form-variant.schema.json',
  'form-data.schema.json',
];
await mkdir(schemaDirectory, { recursive: true });
for (const [fileName, schema] of Object.entries(buildJsonSchemas())) {
  const text = `${JSON.stringify(schema, null, 2)}\n`;
  await writeFile(new URL(fileName, schemaDirectory), text);
  console.log(`schema/${fileName} を書き出しました`);
  if (JAVA_SCHEMAS.includes(fileName)) {
    await writeFile(new URL(fileName, javaSchemaDirectory), text);
    console.log(`packages/pdfbox/…/validation/${fileName} を書き出しました`);
  }
}

await writeFile(
  new URL('../docs/definition-reference.md', import.meta.url),
  `${buildDefinitionReference()}\n`,
);
console.log('docs/definition-reference.md を書き出しました');
