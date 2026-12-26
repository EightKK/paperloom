// 承認済みの基準（samples/baselines）のうち、指定した時点から更新されたものを一覧にする（ADR 0011）。
// CI で、プルリクエストに基準の更新が含まれることを、確認する人に知らせるのに使う。
//
// 使い方：npm run baseline-updates -- <参照>
//   <参照>  比べる元のブランチかコミット（origin/main など）
// GitHub Actions では、警告と、結果の画面（GITHUB_STEP_SUMMARY）にも書く。
// 終了コード：更新の有無によらず 0。調べられなければ 1、引数の誤りは 2
import { appendFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import {
  parseCommandArguments,
  runCommand,
  UsageError,
} from '../../packages/cli/src/lib/arguments.mjs';
import { listBaselineUpdates } from '../lib/baseline-updates.mjs';

const ROOT = fileURLToPath(new URL('../../', import.meta.url));

await runCommand('使い方：npm run baseline-updates -- <参照>', async () => {
  const [reference] = parseCommandArguments(process.argv.slice(2), {}, 1).positionals;
  if (reference === undefined) throw new UsageError('比べる元の参照を指定してください');
  try {
    await report(listBaselineUpdates(ROOT, reference));
    return 0;
  } catch (error) {
    console.error(error instanceof Error ? error.message : error);
    return 1;
  }
});

/** @param {import('../lib/baseline-updates.mjs').BaselineUpdate[]} updates 更新された基準 */
async function report(updates) {
  if (updates.length === 0) {
    console.log('承認済みの基準の更新はありません');
    return;
  }
  const title = `承認済みの基準が ${updates.length} 組、更新されています`;
  const request = 'ページ画像の差分を開き、意図した変更だけであることを確認してください。';
  console.log(title);
  for (const { kind, name } of updates) console.log(`  ${kind} ${name}`);
  if (process.env.GITHUB_ACTIONS === 'true') console.log(`::warning title=${title}::${request}`);
  const summary = process.env.GITHUB_STEP_SUMMARY;
  if (summary === undefined) return;
  const rows = updates.map(({ kind, name }) => `| ${kind} | \`${name}\` |`);
  const lines = [`### ${title}`, '', request, '', '| 更新 | 組 |', '| --- | --- |', ...rows];
  await appendFile(summary, `${lines.join('\n')}\n`);
}
