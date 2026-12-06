#!/usr/bin/env node
/**
 * 帳票定義から、いちばん厳しい（長い・大きい・多い）試験用の印字データを作るコマンド。
 * 作ったデータを render-check で描き、文字のはみ出しや改ページを本番の前に見つける。
 *
 * 使い方：
 *   paperloom-sample-data <帳票定義.json> [基の印字データ.json] [--out <出力.json>]
 * - 基の印字データを渡すと、バーコード・画像に使う項目はその値を使う（長い文字では描けないため）
 * - --out を省くと、標準出力に書く
 * - 終了コード：作れたら 0、帳票定義にエラーがある・基の印字データを読めない・出力のファイルを書けないときは 1、
 *   使い方の誤りは 2
 */
import type { FormData } from '../definition/form-data.js';
import { generateSampleData } from '../tools/generate-sample-data.js';
import { resolveDefinition } from '../validation/resolve-definition.js';
import { validateRecords } from '../validation/validate-data.js';
import { formatIssueReport } from './format-issue-report.js';
import { fileDefinitionLoader, readFormDataFile, readJson } from './read-json.js';
import { parseSampleDataArguments } from './sample-data-arguments.js';
import { writeOutputFile } from './write-output.js';

const USAGE =
  '使い方：paperloom-sample-data <帳票定義.json> [基の印字データ.json] [--out <出力.json>]';

async function main(argv: readonly string[]): Promise<number> {
  const parsed = parseSampleDataArguments(argv);
  if (!parsed.ok) {
    console.error(parsed.message);
    console.error(USAGE);
    return 2;
  }
  const { definitionFile, baseFile, outFile } = parsed.value;
  const input = await readJson(definitionFile);
  const definition = input.ok
    ? await resolveDefinition(input.value, fileDefinitionLoader(definitionFile))
    : { ok: false as const, issues: [input.issue] };
  if (!definition.ok) {
    console.error(formatIssueReport([{ file: definitionFile, issues: definition.issues }], 1));
    return 1;
  }
  let base: FormData | undefined;
  if (baseFile !== undefined) {
    const read = await readFormDataFile(baseFile);
    if (!read.ok) {
      console.error(read.message);
      return 1;
    }
    base = read.value;
  }
  const data = generateSampleData(definition.value, { base });
  const written = await writeData(`${JSON.stringify(data, null, 2)}\n`, outFile, definitionFile);
  // 作ったデータを検証した結果も知らせる（基の印字データのないバーコードの項目が空、など）。
  const issues = validateRecords(definition.value, data).issues;
  if (written && issues.length > 0) {
    console.error(formatIssueReport([{ file: outFile ?? '（標準出力）', issues }], 1));
  }
  return written ? 0 : 1;
}

/** 作ったデータを、--out のファイルか標準出力に書く。書けなければ理由を知らせて false。 */
async function writeData(
  text: string,
  outFile: string | undefined,
  definitionFile: string,
): Promise<boolean> {
  if (outFile === undefined) {
    process.stdout.write(text);
    return true;
  }
  const problem = await writeOutputFile(outFile, text);
  if (problem !== undefined) {
    console.error(problem);
    return false;
  }
  console.error(
    `${outFile} を書き出しました。npm run render-check -- ${definitionFile} ${outFile} で描いて確かめてください`,
  );
  return true;
}

process.exitCode = await main(process.argv.slice(2));
