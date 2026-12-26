// 作例の帳票のバーコードを、描いた結果から読み取り、元の値と比べる（ADR 0012）。
//   すべての帳票：PDF を 600dpi の白黒の画像にして読み取る
//   ラベル（samples/scan-tests.json）：SBPL と ZPL のデータも、203・300・600dpi で書き出し、印字される画像に戻して読み取る
//
// 使い方：npm run build && npm run scan-test [-- オプション]
//   --only <名前>       その組か、帳票の id だけ（何度でも）
//   --fonts <フォルダ>  書体（TTF）。既定は環境変数 PAPERLOOM_FONTS、なければ fonts
//   --out <フォルダ>    描いた結果と result.json の出力先（既定：output/scan-test）
// 前もって必要なもの：Java 21 と Maven、poppler の pdftoppm と pdfinfo
// 終了コード：読み取れない・値が違う・描けないものがあれば 1。引数の誤りは 2。
// 読み取りに対応しない種類（カスタマバーコード）は、数を知らせるだけで失敗にしない
import { mkdir, writeFile } from 'node:fs/promises';
import { availableParallelism } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  parseCommandArguments,
  resolveArgumentPath,
  runCommand,
  UsageError,
} from '../../packages/cli/src/lib/arguments.mjs';
import { buildJavaLibrary, fontDirectoryOf } from '../lib/java-library.mjs';
import { requireFonts } from '../../packages/cli/src/lib/java-renderer.mjs';
import { hasPdftoppm } from '../../packages/cli/src/lib/page-diff.mjs';
import { listScanCases } from '../lib/scan-cases.mjs';
import { runScanJob } from '../lib/scan-runner.mjs';

/** @typedef {import('../lib/scan-runner.mjs').ScanJob} ScanJob */
/** @typedef {import('../lib/scan-runner.mjs').JobResult} JobResult */

const ROOT = fileURLToPath(new URL('../../', import.meta.url));
const PDF_DPI = 600;
const LABEL_DPIS = [203, 300, 600];
/** 同時に動かす java の数の上限。書体を読むので、1つあたり数百 MB を使う。 */
const MAX_PARALLEL = 4;
/** 失敗にする結果と、その説明。読み取りに対応しない種類（unsupported）は含めない。 */
const FAILURES = {
  unreadable: '読み取れません',
  mismatch: '値が違います',
  notDrawn: 'バーコードにできない値なので、描かれていません',
};
/** 1つの組で並べる失敗の数の上限。すべては result.json に残す。 */
const MAX_REPORTED = 5;

await runCommand(
  '使い方：npm run scan-test -- [--only <名前>]... [--fonts <フォルダ>] [--out <フォルダ>]',
  async () => {
    const { values } = parseCommandArguments(
      process.argv.slice(2),
      {
        only: { type: 'string', multiple: true },
        fonts: { type: 'string' },
        out: { type: 'string' },
      },
      0,
    );
    const out =
      values.out === undefined ? join(ROOT, 'output/scan-test') : resolveArgumentPath(values.out);
    try {
      return await main(values.only ?? [], fontDirectoryOf(values.fonts), out);
    } catch (error) {
      if (error instanceof UsageError) throw error;
      console.error(error instanceof Error ? error.message : error);
      return 1;
    }
  },
);

/**
 * @param {readonly string[]} only 組の名前か帳票の id（空ならすべて）
 * @param {string} fonts 書体のフォルダ
 * @param {string} out 出力先
 * @returns {Promise<number>} 終了コード
 */
async function main(only, fonts, out) {
  const jobs = await listJobs(only);
  await requireFonts(fonts);
  if (!hasPdftoppm()) throw new Error('pdftoppm（poppler）が見つかりません');
  const classpath = await buildJavaLibrary();
  await mkdir(out, { recursive: true });
  /** @type {JobResult[]} */
  const results = [];
  const queue = [...jobs];
  const work = async () => {
    for (let job = queue.shift(); job !== undefined; job = queue.shift()) {
      const result = await runScanJob(job, { classpath, fonts, out });
      report(result);
      results.push(result);
    }
  };
  const workers = Math.min(MAX_PARALLEL, availableParallelism());
  await Promise.all(Array.from({ length: workers }, work));
  await writeFile(join(out, 'result.json'), `${JSON.stringify(results, null, 2)}\n`);
  return summarize(results, out);
}

/**
 * @param {readonly string[]} only 組の名前か帳票の id（空ならすべて）
 * @returns {Promise<ScanJob[]>}
 */
async function listJobs(only) {
  const cases = await listScanCases(ROOT);
  const unknown = only.filter((id) => !cases.some(({ name, form }) => name === id || form === id));
  if (unknown.length > 0) {
    throw new UsageError(`--only に、バーコードのある組がありません：${unknown.join('、')}`);
  }
  return cases
    .filter(({ name, form }) => only.length === 0 || only.includes(name) || only.includes(form))
    .flatMap((scanCase) => [
      { scanCase, output: /** @type {const} */ ('pdf'), dpi: PDF_DPI },
      ...(scanCase.isLabel ? LABEL_DPIS : []).flatMap((dpi) => [
        { scanCase, output: /** @type {const} */ ('sbpl'), dpi },
        { scanCase, output: /** @type {const} */ ('zpl'), dpi },
      ]),
    ]);
}

/** @param {JobResult} result 組・形・解像度ごとの結果 */
function report({ name, output, dpi, barcodes, error }) {
  const failures = barcodes.filter(({ status }) => status in FAILURES);
  const isOk = error === undefined && failures.length === 0;
  const count = barcodes.filter(({ status }) => status !== 'unsupported').length;
  console.log(`${isOk ? 'OK' : 'NG'}   ${name} ${output} ${dpi}dpi（${count} 件）${error ?? ''}`);
  for (const failure of failures.slice(0, MAX_REPORTED)) console.log(`       ${describe(failure)}`);
  if (failures.length > MAX_REPORTED) {
    console.log(`       ほか ${failures.length - MAX_REPORTED} 件（すべては result.json）`);
  }
}

/**
 * @param {import('../lib/scan-runner.mjs').BarcodeResult} failure 失敗したバーコード
 * @returns {string} 説明
 */
function describe({ status, symbology, id, path, page, expected, actual }) {
  const where = [page === null ? '' : `${page}ページ`, id, path].filter(Boolean).join(' ');
  const reason = FAILURES[/** @type {keyof typeof FAILURES} */ (status)];
  const read = actual === undefined ? '' : `、読み取った値 ${JSON.stringify(actual)}`;
  return `${where}（${symbology}） ${reason}：元の値 ${JSON.stringify(expected)}${read}`;
}

/**
 * @param {readonly JobResult[]} results すべての結果
 * @param {string} out 出力先
 * @returns {number} 終了コード
 */
function summarize(results, out) {
  const barcodes = results.flatMap((result) => result.barcodes);
  const count = (/** @type {string} */ status) =>
    barcodes.filter((barcode) => barcode.status === status).length;
  const errors = results.filter(({ error }) => error !== undefined).length;
  console.log(
    `\nバーコード ${barcodes.length} 件：一致 ${count('ok')}・読み取れない ${count('unreadable')}・値が違う ${count('mismatch')}・描かれていない ${count('notDrawn')}・読み取りに対応しない種類 ${count('unsupported')}、描けない ${errors} 件（出力先：${out}）`,
  );
  return errors === 0 && Object.keys(FAILURES).every((status) => count(status) === 0) ? 0 : 1;
}
