// 1つの組を Java で描き、すべてのバーコードを読み取って元の値と比べる。
import { execFile } from 'node:child_process';
import { readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { promisify } from 'node:util';
import { scanBarcode } from './barcode-reader.mjs';
import { renderCommandArguments } from '../../packages/cli/src/lib/java-renderer.mjs';
import { readSbpl, readZpl } from './label-data.mjs';
import { pdfPageCount, renderGrayPage } from '../../packages/cli/src/lib/page-diff.mjs';
import { FORMS_DIRECTORY } from './sample-app.mjs';

/** @typedef {import('./label-data.mjs').Bitmap} Bitmap */
/** @typedef {import('./scan-cases.mjs').ScanCase} ScanCase */

/**
 * @typedef {object} ScanJob 描く形と解像度
 * @property {ScanCase} scanCase 組
 * @property {'pdf' | 'sbpl' | 'zpl'} output 描く形
 * @property {number} dpi 画像の解像度（プリンタの呼び名）
 */

/**
 * @typedef {Omit<import('./barcode-reader.mjs').ScanResult, 'status'> & { status: import('./barcode-reader.mjs').ScanResult['status'] | 'notDrawn', symbology: string, path: string, id?: string | undefined, page: number | null }} BarcodeResult
 *   バーコード1つの結果。notDrawn は、バーコードにできない値で、描いていないもの
 */

/** @typedef {{ name: string, output: string, dpi: number, barcodes: BarcodeResult[], error?: string }} JobResult */

const MM_PER_INCH = 25.4;
/** 白黒に分けるしきい値。ラベルプリンタのデータ（LabelPrinterData）と同じにする。 */
const THRESHOLD = 128;
const execute = promisify(execFile);

/**
 * @param {ScanJob} job 描く組と形
 * @param {{ classpath: string, fonts: string, out: string }} context 描くのに要るもの
 * @returns {Promise<JobResult>}
 * @example await runScanJob({ scanCase, output: 'sbpl', dpi: 203 }, context)
 */
export async function runScanJob({ scanCase, output, dpi }, { classpath, fonts, out }) {
  const { name, definition, definitionFile, dataFile } = scanCase;
  try {
    const file = join(out, `${name}-${dpi}.${output}`);
    const trace = `${file}.trace.json`;
    const rendering = { definition: definitionFile, data: dataFile, file, fonts, trace };
    const language = output === 'pdf' ? [] : ['--printer-language', output, '--dpi', String(dpi)];
    const args = renderCommandArguments(classpath, { ...rendering, assets: FORMS_DIRECTORY });
    await execute('java', [...args, ...language]);
    const pages = await pagesOf(file, output, dpi);
    const barcodes = barcodesOf(definition, JSON.parse(await readFile(trace, 'utf8')));
    if (barcodes.length === 0) throw new Error('描いた結果にバーコードがありません');
    /** @type {BarcodeResult[]} */
    const results = [];
    for (const { page, boundsMm, symbology, text, path, id } of barcodes) {
      if (page === null || !boundsMm) {
        results.push({ status: 'notDrawn', expected: text, symbology, path, id, page });
        continue;
      }
      const image = pages(page);
      const scanned = await scanBarcode(image, actualDpi(output, dpi), {
        symbology,
        text,
        boundsMm,
      });
      results.push({ ...scanned, symbology, path, id, page });
    }
    return { name, output, dpi, barcodes: results };
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    return { name, output, dpi, barcodes: [], error: message };
  }
}

/**
 * ラベルプリンタの多くは 1mm あたりのドットの数で作られていて、203dpi は 8 ドット/mm（203.2dpi）である。
 *
 * @param {string} output 描く形
 * @param {number} dpi 解像度の呼び名
 * @returns {number} 実際の解像度
 */
function actualDpi(output, dpi) {
  const exact = Math.round(dpi / MM_PER_INCH) * MM_PER_INCH;
  return output !== 'pdf' && Math.abs(exact - dpi) < 1 ? exact : dpi;
}

/**
 * @param {string} file 描いたファイル
 * @param {ScanJob['output']} output 描く形
 * @param {number} dpi PDF を画像にする解像度
 * @returns {Promise<(page: number) => Bitmap>} ページの画像を返す関数（1 から）
 */
async function pagesOf(file, output, dpi) {
  if (output === 'pdf') return pdfPages(file, dpi);
  const data = await readFile(file);
  const labels = output === 'sbpl' ? readSbpl(data) : readZpl(data);
  return (page) => pageAt(labels[page - 1], page);
}

/**
 * 高い解像度の A4 は1ページで約 35MB になるので、最後に使ったページだけを残す。
 *
 * @param {string} file PDF
 * @param {number} dpi 解像度
 * @returns {(page: number) => Bitmap}
 */
function pdfPages(file, dpi) {
  const count = pdfPageCount(file);
  /** @type {{ page: number, image: Bitmap } | undefined} */
  let last;
  return (page) => {
    if (last?.page === page) return last.image;
    if (page > count) return pageAt(undefined, page);
    const { width, height, pixels } = renderGrayPage(file, page, dpi);
    const image = { width, height, pixels: pixels.map((value) => (value < THRESHOLD ? 0 : 255)) };
    last = { page, image };
    return image;
  };
}

/**
 * @param {Bitmap | undefined} image 画像
 * @param {number} page 何ページ目か
 * @returns {Bitmap}
 */
function pageAt(image, page) {
  if (image === undefined) throw new Error(`描いた結果に ${page} ページ目がありません`);
  return image;
}

/**
 * 記録から、試験するバーコードを取り出す。バーコードにできない値で描けなかったものも、位置のないまま含める。
 *
 * @param {unknown} definition 帳票定義
 * @param {import('@paperloom/core').RenderTrace} trace 描画の記録
 */
export function barcodesOf(definition, { entries }) {
  return entries.flatMap((entry) => {
    const { path, componentId: id, visible, hiddenReason, value, displayText, page } = entry;
    const symbology = symbologyAt(definition, path);
    const isFailed = hiddenReason === 'renderError';
    // 値が空のバーコードと、条件で隠したバーコードは描かない。
    if (symbology === undefined || (!isFailed && (!visible || !displayText))) return [];
    const text = displayText ?? String(value ?? '');
    const boundsMm = isFailed ? undefined : entry.boundsMm;
    return [{ path, id, page, boundsMm, symbology, text }];
  });
}

/**
 * @param {unknown} definition 帳票定義
 * @param {string} path 部品か列の場所（JSON Pointer）
 * @returns {import('@paperloom/core').BarcodeSymbology | undefined} バーコードの種類。バーコードでなければ undefined
 */
function symbologyAt(definition, path) {
  /** @type {any} */
  let node = definition;
  for (const key of path.split('/').slice(1)) node = node?.[key];
  return node?.symbology ?? node?.barcode?.symbology;
}
