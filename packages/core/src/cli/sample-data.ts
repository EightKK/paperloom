#!/usr/bin/env node
/**
 * 帳票定義から、いちばん厳しい（長い・大きい・多い）試験用の印字データを作るコマンド。
 * 作ったデータを render-check で描き、文字のはみ出しや改ページを本番の前に見つける。
 *
 * 使い方：
 *   paperloom-sample-data <帳票定義.json> [基の印字データ.json] [--out <出力.json>]
 *   paperloom-sample-data <帳票定義.json> [基の印字データ.json] --cases <フォルダ> [--seed <番号>]
 * - 基の印字データを渡すと、バーコード・画像に使う項目はその値を使う（長い文字では描けないため）
 * - --out を省くと、標準出力に書く
 * - --cases を付けると、行数の境界・文字の幅・条件の分岐などの試験データ（正常系）と、誤りのある試験データ（異常系）を
 *   フォルダに書く。規則と中身は generate-sample-cases.ts
 * - 終了コード：作れたら 0、帳票定義にエラーがある・基の印字データを読めないか形が違う・出力のファイルを書けないときは 1、
 *   使い方の誤り（帳票定義がない、知らないオプション、多すぎるファイルなど）は 2
 */
import type { FormData } from '../definition/form-data.js';
import { generateSampleData } from '../tools/generate-sample-data.js';
import { generateSampleCases } from '../tools/sample-cases/generate-sample-cases.js';
import { validateRecords } from '../validation/validate-data.js';
import { formatIssueReport } from './format-issue-report.js';
import { loadDefinitionFile, readFormDataFile } from './read-json.js';
import { parseSampleDataArguments } from './sample-data-arguments.js';
import { writeSampleCases } from './write-sample-cases.js';
import { writeOutputFile } from './write-output.js';

const USAGE =
  '使い方：paperloom-sample-data <帳票定義.json> [基の印字データ.json] [--out <出力.json> | --cases <フォルダ> [--seed <番号>]]';

async function main(argv: readonly string[]): Promise<number> {
  const parsed = parseSampleDataArguments(argv);
  if (!parsed.ok) {
    console.error(parsed.message);
    console.error(USAGE);
    return 2;
  }
  const { definitionFile, baseFile, outFile, casesDirectory, seed } = parsed.value;
  const definition = await loadDefinitionFile(definitionFile);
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
  if (casesDirectory !== undefined) {
    return writeSampleCases(casesDirectory, generateSampleCases(definition.value, { base, seed }));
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
