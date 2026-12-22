// GS1 の AI の規則の表（Java のライブラリが GS1 の値の検査に使う）を、bwip-js の barcode.ps から作り直す。
// 使い方：npm run gs1-syntax（bwip-js を上げたら実行する。表が古いままだと test/consistency/gs1-syntax.test.ts が失敗する）
import { writeFile } from 'node:fs/promises';
import {
  buildGs1Syntax,
  formatGs1Syntax,
  GS1_SYNTAX_FILE,
  readBwipJs,
} from '../lib/gs1-syntax.mjs';

const { barcodePs, version } = await readBwipJs();
const syntax = buildGs1Syntax(barcodePs, version);
await writeFile(GS1_SYNTAX_FILE, formatGs1Syntax(syntax));
console.log(
  `packages/pdfbox/…/barcode/gs1-syntax.json を書き出しました（bwip-js ${version}、AI ${Object.keys(syntax.ais).length} 件）`,
);
