import { mkdir } from 'node:fs/promises';
import { join } from 'node:path';
import { errorReasonOf } from '../definition/unknown-value.js';
import type { SampleCasesResult } from '../tools/sample-cases/sample-case.js';
import { formatIssueReport } from './format-issue-report.js';
import { writeOutputFile } from './write-output.js';

/**
 * 規則ごとの試験データを、フォルダに書き出す。
 *
 * | ファイル | 中身 |
 * |---|---|
 * | `<名前>.json` | 正常系の印字データ |
 * | `invalid.json` | 異常系の印字データをすべて並べた配列 |
 * | `cases.json` | 生成規則の版・seed・データごとの説明と、想定するページ数と診断 |
 *
 * @returns 終了コード。作れない・書けないときは 1
 * @example await writeSampleCases('output/cases', generateSampleCases(definition, { base, seed: 1 }))
 */
export async function writeSampleCases(
  directory: string,
  result: SampleCasesResult,
): Promise<number> {
  if (!result.ok) {
    console.error(formatIssueReport([{ file: '基の印字データ', issues: result.issues }], 1));
    console.error('試験データを作れません。問題のない印字データを、2つ目の引数に指定してください');
    return 1;
  }
  const { valid, invalid, ...rest } = result.value;
  const summary = {
    ...rest,
    // 印字データは別のファイルにあるので、説明だけを書く。
    valid: valid.map((item) => ({ ...item, records: undefined })),
    invalid: invalid.map((item) => ({ ...item, record: undefined })),
  };
  const files: [string, unknown][] = [
    ...valid.map(({ id, records }): [string, unknown] => [`${id}.json`, records]),
    ['invalid.json', invalid.map(({ record }) => record)],
    ['cases.json', summary],
  ];
  try {
    await mkdir(directory, { recursive: true });
  } catch (error) {
    console.error(`${directory} を作れません（${errorReasonOf(error)}）`);
    return 1;
  }
  for (const [name, value] of files) {
    const problem = await writeOutputFile(
      join(directory, name),
      `${JSON.stringify(value, null, 2)}\n`,
    );
    if (problem === undefined) continue;
    console.error(problem);
    return 1;
  }
  console.error(
    `${directory} に、正常系 ${valid.length} 件と異常系 ${invalid.length} 件を書き出しました`,
  );
  return 0;
}
