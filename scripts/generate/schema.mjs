// core の zod スキーマから JSON Schema と項目一覧を生成する（ADR 0002）。
// 使い方：npm run schema（core をビルドしてから実行する）
import { mkdir, writeFile } from 'node:fs/promises';
import { buildDefinitionReference, buildJsonSchemas } from '@paperloom/core';
import {
  JAVA_SCHEMA_DIRECTORY,
  JAVA_SCHEMA_FILES,
  SCHEMA_DIRECTORY,
} from '../lib/schema-files.mjs';

await mkdir(SCHEMA_DIRECTORY, { recursive: true });
for (const [fileName, schema] of Object.entries(buildJsonSchemas())) {
  const text = `${JSON.stringify(schema, null, 2)}\n`;
  await writeFile(new URL(fileName, SCHEMA_DIRECTORY), text);
  console.log(`schema/${fileName} を書き出しました`);
  if (JAVA_SCHEMA_FILES.includes(fileName)) {
    await writeFile(new URL(fileName, JAVA_SCHEMA_DIRECTORY), text);
    console.log(`packages/pdfbox/…/validation/${fileName} を書き出しました`);
  }
}

await writeFile(
  new URL('../../docs/definition-reference.md', import.meta.url),
  `${buildDefinitionReference()}\n`,
);
console.log('docs/definition-reference.md を書き出しました');
