// サンプルアプリをヘッドレスの Chrome で開き、印刷用のPDFを作ってページ数を確かめる（開発標準 8章）。
// サーバー側でPDFを作る方式（ADR 0001）の試作も兼ねる。
//
// 使い方：npm run build && npm run print-check
// - Chrome の場所は環境変数 CHROME_PATH で指定できる
// - PDF は output/ に書き出す
// - 終了コード：ページ数が期待と違う、または検証結果・描画の診断にエラーがあれば 1
import { mkdir, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { countPdfPages, readIssues, withAppInChrome } from './lib/chrome.mjs';

const APP_DIRECTORY = fileURLToPath(
  new URL('../examples/business-app/frontend/dist/', import.meta.url),
);
const OUTPUT = fileURLToPath(new URL('../output/', import.meta.url));

/** 確かめる組み合わせと、期待するページ数。 */
const CASES = [
  { name: 'item-label-v1-batch', query: 'form=itemLabel&version=1&dataset=batch', pages: 3 },
  { name: 'item-label-v2-batch', query: 'form=itemLabel&version=2&dataset=batch', pages: 3 },
  { name: 'item-label-v2-long-text', query: 'form=itemLabel&version=2&dataset=longText', pages: 1 },
  { name: 'delivery-note-short', query: 'form=deliveryNote&version=1&dataset=short', pages: 1 },
  { name: 'delivery-note-long', query: 'form=deliveryNote&version=1&dataset=long', pages: 2 },
  { name: 'shipping-slip', query: 'form=shippingSlip&version=1&dataset=standard', pages: 4 },
  {
    name: 'printer-check-scale',
    query: 'form=printerCheckScale&version=1&dataset=standard',
    pages: 1,
  },
  {
    name: 'printer-check-barcode',
    query: 'form=printerCheckBarcode&version=1&dataset=standard',
    pages: 1,
  },
  { name: 'format-demo-a', query: 'form=formatDemoA&version=1&dataset=standard', pages: 1 },
  { name: 'format-demo-b', query: 'form=formatDemoB&version=1&dataset=standard', pages: 1 },
  { name: 'chain-store-slip', query: 'form=chainStoreSlip&version=1&dataset=standard', pages: 2 },
  {
    name: 'gs1-logistic-label',
    query: 'form=gs1LogisticLabel&version=1&dataset=standard',
    pages: 3,
  },
  { name: 'jama-parts-tag', query: 'form=jamaPartsTag&version=1&dataset=standard', pages: 3 },
  {
    name: 'inspection-certificate',
    query: 'form=inspectionCertificate&version=1&dataset=standard',
    pages: 2,
  },
  {
    name: 'inspection-certificate-en',
    query: 'form=inspectionCertificateEn&version=1&dataset=standard',
    pages: 2,
  },
  {
    name: 'qualified-invoice',
    query: 'form=qualifiedInvoice&version=1&dataset=standard',
    pages: 2,
  },
  { name: 'estimate', query: 'form=estimate&version=1&dataset=standard', pages: 1 },
  { name: 'waybill', query: 'form=waybill&version=1&dataset=standard', pages: 2 },
  { name: 'payslip', query: 'form=payslip&version=1&dataset=standard', pages: 2 },
  { name: 'work-order', query: 'form=workOrder&version=1&dataset=standard', pages: 2 },
  {
    name: 'commercial-invoice',
    query: 'form=commercialInvoice&version=1&dataset=standard',
    pages: 1,
  },
  { name: 'address-labels', query: 'form=addressLabels&version=1&dataset=standard', pages: 2 },
  {
    name: 'address-labels-skip-11',
    query: 'form=addressLabels&version=1&dataset=standard&labelSkip=11',
    pages: 3,
  },
  { name: 'envelope-naga3', query: 'form=envelopeNaga3&version=1&dataset=standard', pages: 2 },
  { name: 'delivery-set', query: 'form=deliverySet&version=1&dataset=standard', pages: 6 },
  { name: 'barcode-catalog', query: 'form=barcodeCatalog&version=1&dataset=standard', pages: 1 },
  { name: 'carton-label', query: 'form=cartonLabel&version=1&dataset=standard', pages: 3 },
  { name: 'bin-labels', query: 'form=binLabels&version=1&dataset=standard', pages: 1 },
  { name: 'pass-certificate', query: 'form=passCertificate&version=1&dataset=standard', pages: 2 },
  { name: 'bom-list', query: 'form=bomList&version=1&dataset=standard', pages: 3 },
  {
    name: 'outsourcing-order',
    query: 'form=outsourcingOrder&version=1&dataset=standard',
    pages: 2,
  },
  {
    name: 'process-traveler',
    query: 'form=processTraveler&version=1&dataset=running',
    pages: 2,
  },
  {
    name: 'work-instruction',
    query: 'form=workInstruction&version=1&dataset=allOperations',
    pages: 12,
  },
  {
    name: 'process-traveler-v2',
    query: 'form=processTraveler&version=2&dataset=running',
    pages: 2,
  },
  { name: 'sales-ledger', query: 'form=salesLedger&version=1&dataset=standard', pages: 2 },
  {
    name: 'nonconformance-report',
    query: 'form=nonconformanceReport&version=1&dataset=standard',
    pages: 2,
  },
  {
    name: 'printer-check-barcode-v2',
    query: 'form=printerCheckBarcode&version=2&dataset=standard',
    pages: 1,
  },
  { name: 'packing-list', query: 'form=packingList&version=1&dataset=standard', pages: 4 },
  { name: 'export-case-mark', query: 'form=exportCaseMark&version=1&dataset=standard', pages: 5 },
  { name: 'kanban-cards', query: 'form=kanbanCards&version=1&dataset=standard', pages: 2 },
  {
    name: 'shift-production-report',
    query: 'form=shiftProductionReport&version=1&dataset=standard',
    pages: 3,
  },
  { name: 'purchase-slip', query: 'form=purchaseSlip&version=1&dataset=standard', pages: 3 },
  {
    name: 'parts-quotation',
    query: 'form=partsQuotation&version=1&dataset=standard',
    pages: 2,
  },
];

async function checkCase(page, baseUrl, testCase) {
  await page.goto(`${baseUrl}?${testCase.query}`);
  await page.waitForSelector('.pl-document[data-pl-ready="true"]', { timeout: 15_000 });
  const issues = await readIssues(page);
  // 背景のグラフィックを印刷しない設定（ブラウザの既定）でも、塗りが出ることを確かめる。
  const pdf = await page.pdf({ preferCSSPageSize: true, printBackground: false });
  await writeFile(join(OUTPUT, `${testCase.name}.pdf`), pdf);
  return { pages: countPdfPages(pdf), issues };
}

await mkdir(OUTPUT, { recursive: true });
const failures = await withAppInChrome(APP_DIRECTORY, {}, async (page, url) => {
  let count = 0;
  for (const testCase of CASES) {
    const result = await checkCase(page, url, testCase);
    // ページ数が合っていても、エラー（はみ出し・描けないバーコードなど）のある PDF は期待どおりではない。
    const errors = result.issues.filter((issue) => issue.severity === 'error').length;
    const ok = result.pages === testCase.pages && errors === 0;
    count += ok ? 0 : 1;
    const errorNote = errors === 0 ? '' : `、エラー ${errors} 件`;
    console.log(
      `${ok ? 'OK  ' : 'NG  '} ${testCase.name}：${result.pages} ページ（期待 ${testCase.pages}）${errorNote}`,
    );
    for (const issue of result.issues) {
      console.log(`       ${issue.severity} ${issue.code} ${issue.path} ${issue.message}`);
    }
  }
  return count;
});
process.exitCode = failures === 0 ? 0 : 1;
