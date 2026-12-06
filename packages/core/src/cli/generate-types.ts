#!/usr/bin/env node
/**
 * 帳票定義の inputs から、印字データの型（TypeScript の interface と Java の record）を作るコマンド。
 *
 * 使い方：
 *   paperloom-generate-types <帳票定義.json> [--ts <出力.ts>] [--java <出力.java> --package <パッケージ>]
 * - --ts・--java のどちらも省くと、TypeScript の型を標準出力に書く
 * - --package は Java のパッケージの名前（com.example.forms など）
 * - 終了コード：作れたら 0、帳票定義にエラーがある・出力のファイルを書けないときは 1、使い方の誤り
 *   （オプションの値がない、--package が Java のパッケージの名前でないなど）は 2
 */
import { generateJavaRecord } from '../tools/generate-java-record.js';
import { generateTypeScriptTypes } from '../tools/generate-types.js';
import { resolveDefinition } from '../validation/resolve-definition.js';
import { formatIssueReport } from './format-issue-report.js';
import { parseGenerateTypesArguments } from './generate-types-arguments.js';
import { fileDefinitionLoader, readJson } from './read-json.js';
import { writeOutputFile } from './write-output.js';

const USAGE =
  '使い方：paperloom-generate-types <帳票定義.json> [--ts <出力.ts>] [--java <出力.java> --package <パッケージ>]';

async function main(argv: readonly string[]): Promise<number> {
  const parsed = parseGenerateTypesArguments(argv);
  if (!parsed.ok) {
    console.error(parsed.message);
    console.error(USAGE);
    return 2;
  }
  const { definitionFile, tsFile, javaFile, packageName } = parsed.value;
  const input = await readJson(definitionFile);
  const definition = input.ok
    ? await resolveDefinition(input.value, fileDefinitionLoader(definitionFile))
    : { ok: false as const, issues: [input.issue] };
  if (!definition.ok) {
    console.error(formatIssueReport([{ file: definitionFile, issues: definition.issues }], 1));
    return 1;
  }
  if (tsFile === undefined && javaFile === undefined) {
    process.stdout.write(generateTypeScriptTypes(definition.value));
    return 0;
  }
  const outputs = [
    ...(tsFile === undefined
      ? []
      : [{ file: tsFile, text: generateTypeScriptTypes(definition.value) }]),
    ...(javaFile === undefined || packageName === undefined
      ? []
      : [{ file: javaFile, text: generateJavaRecord(definition.value, { packageName }) }]),
  ];
  for (const { file, text } of outputs) {
    const problem = await writeOutputFile(file, text);
    if (problem !== undefined) {
      console.error(problem);
      return 1;
    }
    console.error(`${file} を書き出しました`);
  }
  return 0;
}

process.exitCode = await main(process.argv.slice(2));
