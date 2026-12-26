// サンプルアプリをヘッドレスの Chrome で開き、印刷用のPDFを作ってページ数を確かめる（開発標準 8章）。
// サーバー側でPDFを作る方式（ADR 0001）の試作も兼ねる。
//
// 使い方：npm run build && npm run print-check
// - 確かめる組は、帳票の一覧（samples/catalog.json）の、試し刷りのデータがある帳票の
//   すべての版とデータの組（compare-renderers と同じ）。期待するページ数は下の EXPECTED_PAGES に書く
// - Java のテストと同じ帳票定義と印字データで改ページを確かめる組（test/rendering/print-pages/cases.json）も描く。
//   期待するページ数は cases.json に書く
// - Chrome の場所は環境変数 CHROME_PATH で指定できる
// - PDF は output/print-check/ に書き出す
// - 終了コード：ページ数が期待と違う、検証結果・描画の診断にエラーがある、描けない、期待するページ数の書き漏れ・
//   書き残しがあれば 1。引数を付けたら 2
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseCommandArguments, runCommand } from '../../packages/cli/src/lib/arguments.mjs';
import { countPdfPages, withAppInChrome } from '../../packages/cli/src/lib/chrome.mjs';
import { listCompareCases } from '../../packages/cli/src/lib/form-cases.mjs';
import { printCheckCases, printPagesCases } from '../lib/print-cases.mjs';
import {
  APP_DIRECTORY,
  APP_NOT_BUILT_MESSAGE,
  FORMS_DIRECTORY,
  FORMS_MOUNTS,
  isAppBuilt,
} from '../lib/sample-app.mjs';
import { renderFormPage } from '../../packages/cli/src/lib/form-page.mjs';

const USAGE =
  '使い方：npm run build && npm run print-check（引数はない。いつもすべての組を確かめる）';

const OUTPUT = fileURLToPath(new URL('../../output/print-check/', import.meta.url));
/** ブラウザと Java の両方で確かめる組（帳票定義・印字データ・cases.json）のフォルダ。 */
const PRINT_PAGES_DIRECTORY = fileURLToPath(
  new URL('../../test/rendering/print-pages/', import.meta.url),
);
/** サンプルアプリの配信で、PRINT_PAGES_DIRECTORY を割り当てる URL の先頭部分。 */
const PRINT_PAGES_PREFIX = '/print-pages/';

/** 帳票の一覧の組（<帳票の id>-v<版>-<データの id>）ごとの、期待するページ数。 */
const EXPECTED_PAGES = {
  'itemLabel-v1-batch': 3,
  'itemLabel-v1-longText': 1,
  'itemLabel-v2-batch': 3,
  'itemLabel-v2-longText': 1,
  'deliveryNote-v1-short': 1,
  'deliveryNote-v1-long': 2,
  'shippingSlip-v1-standard': 4,
  'printerCheckScale-v1-standard': 1,
  'printerCheckBarcode-v1-standard': 1,
  'printerCheckBarcode-v2-standard': 1,
  'formatDemoA-v1-standard': 1,
  'formatDemoB-v1-standard': 1,
  'chainStoreSlip-v1-standard': 2,
  'gs1LogisticLabel-v1-standard': 3,
  'jamaPartsTag-v1-standard': 3,
  'inspectionCertificate-v1-standard': 2,
  'inspectionCertificateEn-v1-standard': 2,
  'inspectionCertificateEn-v1-japaneseData': 2,
  'qualifiedInvoice-v1-standard': 2,
  'estimate-v1-standard': 1,
  'waybill-v1-standard': 2,
  'payslip-v1-standard': 2,
  'workOrder-v1-standard': 2,
  'workOrder-v2-standard': 2,
  'commercialInvoice-v1-standard': 1,
  'addressLabels-v1-standard': 2,
  'envelopeNaga3-v1-standard': 2,
  'deliverySet-v1-standard': 6,
  'barcodeCatalog-v1-standard': 1,
  'cartonLabel-v1-standard': 3,
  'binLabels-v1-standard': 1,
  'passCertificate-v1-standard': 2,
  'passCertificate-v2-standard': 2,
  'bomList-v1-standard': 3,
  'outsourcingOrder-v1-standard': 2,
  'processTraveler-v1-running': 2,
  'processTraveler-v2-running': 2,
  'workInstruction-v1-allOperations': 12,
  'workInstruction-v2-allOperations': 12,
  'salesLedger-v1-standard': 2,
  'customerADeliveryNote-v1-standard': 1,
  'customerADeliveryNote-v2-standard': 1,
  'customerAPlant2DeliveryNote-v1-standard': 1,
  'customerBDeliveryNote-v1-standard': 2,
  'customerSalesList-v1-standard': 3,
  'monthlyStockList-v1-standard': 2,
  'dimensionInspectionReport-v1-standard': 1,
  'nonconformanceReport-v1-standard': 2,
  'packingList-v1-standard': 4,
  'packingList-v2-standard': 4,
  'exportCaseMark-v1-standard': 5,
  'exportCaseMark-v2-standard': 5,
  'kanbanCards-v1-standard': 2,
  'kanbanCards-v2-standard': 2,
  'shiftProductionReport-v1-standard': 3,
  'shiftProductionReport-v2-standard': 3,
  'purchaseSlip-v1-standard': 3,
  'partsQuotation-v1-standard': 2,
};

/** 帳票の一覧の組のほかに確かめる指定。ラベルを11枚飛ばすと、2枚目の用紙にまたがる。 */
const EXTRA_CASES = [
  {
    name: 'addressLabels-v1-standard-labelSkip11',
    query: 'form=addressLabels&version=1&dataset=standard&labelSkip=11',
    pages: 3,
  },
];

/**
 * 1つの組を描いて、期待するページ数とエラーのなさを確かめる。
 *
 * @param {import('playwright-core').Page} page Chrome のページ
 * @param {string} baseUrl サンプルアプリの URL
 * @param {{ name: string, query: string, pages: number }} testCase 描く組と、期待するページ数
 * @returns {Promise<boolean>} 期待どおりなら true
 */
async function checkCase(page, baseUrl, testCase) {
  const { issues, loadError, pdf } = await renderFormPage(page, `${baseUrl}?${testCase.query}`);
  if (pdf === undefined) {
    console.log(`NG   ${testCase.name}：描けませんでした ${loadError}`);
    printIssues(issues);
    return false;
  }
  await writeFile(join(OUTPUT, `${testCase.name}.pdf`), pdf);
  const pages = countPdfPages(pdf);
  // ページ数が合っていても、エラー（はみ出し・描けないバーコードなど）のある PDF は期待どおりではない。
  const errors = issues.filter((issue) => issue.severity === 'error').length;
  const ok = pages === testCase.pages && errors === 0;
  const errorNote = errors === 0 ? '' : `、エラー ${errors} 件`;
  console.log(
    `${ok ? 'OK  ' : 'NG  '} ${testCase.name}：${pages} ページ（期待 ${testCase.pages}）${errorNote}`,
  );
  printIssues(issues);
  return ok;
}

/** @param {readonly import('../../packages/cli/src/lib/chrome.mjs').ScreenIssue[]} issues 検証結果と描画の診断 */
function printIssues(issues) {
  for (const issue of issues) {
    console.log(`       ${issue.severity} ${issue.code} ${issue.path} ${issue.message}`);
  }
}

/**
 * 期待するページ数の書き漏れと書き残しを知らせる。
 *
 * @param {readonly string[]} missing 期待するページ数のない組の名前
 * @param {readonly string[]} unknown 帳票の一覧にない組の名前
 * @returns {number} 書き漏れと書き残しの数
 */
function reportExpectationGaps(missing, unknown) {
  for (const name of missing) {
    console.log(
      `NG   ${name}：期待するページ数がありません（print-check.mjs の EXPECTED_PAGES に書く）`,
    );
  }
  for (const name of unknown) {
    console.log(`NG   ${name}：帳票の一覧にない組です（EXPECTED_PAGES から消す）`);
  }
  return missing.length + unknown.length;
}

async function main() {
  if (!(await isAppBuilt())) {
    console.error(APP_NOT_BUILT_MESSAGE);
    return 1;
  }
  const catalog = JSON.parse(await readFile(join(FORMS_DIRECTORY, 'catalog.json'), 'utf8'));
  const catalogCases = listCompareCases(catalog, FORMS_DIRECTORY, []);
  const { cases, missing, unknown } = printCheckCases(catalogCases, EXPECTED_PAGES);
  const printPages = JSON.parse(await readFile(join(PRINT_PAGES_DIRECTORY, 'cases.json'), 'utf8'));
  const sharedCases = printPagesCases(printPages, PRINT_PAGES_PREFIX);
  let failures = reportExpectationGaps(missing, unknown);
  await mkdir(OUTPUT, { recursive: true });
  const mounts = { ...FORMS_MOUNTS, [PRINT_PAGES_PREFIX]: PRINT_PAGES_DIRECTORY };
  failures += await withAppInChrome(APP_DIRECTORY, mounts, async (page, url) => {
    let count = 0;
    for (const testCase of [...cases, ...EXTRA_CASES, ...sharedCases]) {
      count += (await checkCase(page, url, testCase)) ? 0 : 1;
    }
    return count;
  });
  return failures === 0 ? 0 : 1;
}

await runCommand(USAGE, async () => {
  parseCommandArguments(process.argv.slice(2), {}, 0);
  return main();
});
