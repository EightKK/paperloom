#!/usr/bin/env node
/**
 * 帳票定義と印字データを検証するコマンド。AIが定義を書いた後の確認に使う（開発標準 13章）。
 *
 * 使い方：
 *   paperloom-validate <帳票定義.json> [印字データ.json] [--json] [--quiet] [--lint …]
 *   paperloom-validate --catalog <catalog.json> [--json] [--quiet] [--lint …]
 * - --lint を付けると、帳票定義の点検（lint.*、警告）も行う。--min-font-pt <pt>（読める最も小さい文字。
 *   省略すると DEFAULT_LINT_MIN_FONT_PT）、--dpi <dpi>（ラベルプリンタの解像度。バーコードのモジュールの幅を確かめる）、
 *   --monochrome（白黒のプリンタ。色を知らせる）で基準を決める
 * - --catalog を付けると、カタログと、そこに書かれたすべての版・印字データを検証する
 * - --json を付けると、結果をJSONで出力する
 * - --quiet を付けると、問題のあるファイルだけを出力する（AIが読む量を減らす）
 * - 終了コード：エラーがあれば 1、なければ 0（警告だけなら 0）。使い方の誤り（ファイルやオプションの値がない、
 *   --dpi・--min-font-pt が正の数でない、--lint なしで点検の基準を書いた、知らないオプション、多すぎるファイル、
 *   --catalog とファイルの両方など）は 2
 */
import { hasErrors } from '../validation/issue.js';
import { formatIssueReport, reportsWithProblems, type FileIssues } from './format-issue-report.js';
import { parseValidateArguments } from './validate-arguments.js';
import { validateCatalogFiles } from './validate-catalog-files.js';
import { validateFiles } from './validate-files.js';

const USAGE = [
  '使い方：paperloom-validate <帳票定義.json> [印字データ.json] [--json] [--quiet] [--lint]',
  '　　　　paperloom-validate --catalog <catalog.json> [--json] [--quiet] [--lint]',
  '点検（--lint）の基準：[--min-font-pt <pt>] [--dpi <dpi>] [--monochrome]',
].join('\n');

async function main(argv: readonly string[]): Promise<number> {
  const parsed = parseValidateArguments(argv);
  if (!parsed.ok) {
    console.error(parsed.message);
    console.error(USAGE);
    return 2;
  }
  const { catalogFile, files, asJson, isQuiet, lint } = parsed.value;
  let reports: FileIssues[];
  if (catalogFile !== undefined) {
    reports = await validateCatalogFiles(catalogFile, lint);
  } else if (files[0] !== undefined) {
    reports = await validateFiles(files[0], files[1], lint);
  } else {
    console.error(USAGE);
    return 2;
  }
  const shown = isQuiet ? reportsWithProblems(reports) : reports;
  console.log(asJson ? JSON.stringify(shown, null, 2) : formatIssueReport(shown, reports.length));
  return reports.some((report) => hasErrors(report.issues)) ? 1 : 0;
}

process.exitCode = await main(process.argv.slice(2));
