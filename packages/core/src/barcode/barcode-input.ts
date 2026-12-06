import { encodeJapanPost } from './japan-post.js';
// 型だけの読み込みなので、render-barcode.ts との間で実行時の循環にはならない。
import type { BarcodeSymbology } from './render-barcode.js';

/**
 * バーコードの値を、bwip-js に渡す種類と文字にする。bwip-js が受け付けてしまう値や、bwip-js の例外の理由が
 * 分かりにくい値は、Java の描画（packages/pdfbox）と同じ決まりで先に断る（ブラウザだけが、読み取れない・
 * 中身の欠けたバーコードを描くのを防ぐ）。
 */

export type BwipInput =
  | { readonly ok: true; readonly bcid: string; readonly text: string }
  | { readonly ok: false; readonly problem: string };

/** 帳票定義の名前と bwip-js の名前が違うもの。NW-7 は bwip-js では rationalizedCodabar。 */
const BWIP_NAMES: ReadonlyMap<BarcodeSymbology, string> = new Map([
  ['codabar', 'rationalizedCodabar'],
  ['gs1-datamatrix', 'gs1datamatrix'],
]);

/** 数字だけで書く種類の桁数の決まり。 */
interface DigitRule {
  readonly name: string;
  /** チェックディジットを除いた桁数。 */
  readonly length: number;
  /** length 桁か、チェックディジットを付けた length + 1 桁の数字。 */
  readonly pattern: RegExp;
}

/**
 * 数字だけで書く種類。チェックディジットを除いた桁数か、付けた桁数の数字だけを受け付ける。bwip-js は空白の後の
 * アドオン（4901234567894 12）も受け付けるが、Java は描かないので断る。
 */
const DIGIT_SYMBOLOGIES: ReadonlyMap<BarcodeSymbology, DigitRule> = new Map([
  ['ean13', { name: 'EAN-13', length: 12, pattern: /^[0-9]{12,13}$/ }],
  ['upca', { name: 'UPC-A', length: 11, pattern: /^[0-9]{11,12}$/ }],
  ['ean8', { name: 'EAN-8', length: 7, pattern: /^[0-9]{7,8}$/ }],
]);

/** GS1 の AI で書く種類。bwip-js は A や ) の1文字だけの値を、データを捨てて描いてしまう。 */
const GS1_SYMBOLOGIES: readonly BarcodeSymbology[] = ['gs1-128', 'gs1-datamatrix'];

/**
 * 対になっていないサロゲート（UTF-16 の片割れ）。文字化けや、文字の途中で切った値で起きる。bwip-js は
 * 「URI malformed」の例外になり、理由が分かりにくいので先に断る。
 */
const LONE_SURROGATE = /[\ud800-\udbff](?![\udc00-\udfff])|(?<![\ud800-\udbff])[\udc00-\udfff]/;

/**
 * Code 128 に使えない文字（ASCII 以外）。bwip-js は ASCII 以外も符号にしてしまうが、仕様（ASCII だけ）と
 * Java の描画に合わせて受け付けない（ブラウザだけが、読み取り機で文字化けするバーコードを描くのを防ぐ）。
 */
const NON_ASCII = /[^\x00-\x7f]/u;

type ValueRule = (symbology: BarcodeSymbology, value: string) => string | undefined;

const VALUE_RULES: readonly ValueRule[] = [
  (_, value) =>
    LONE_SURROGATE.test(value)
      ? '対になっていないサロゲート（文字の片割れ）を含んでいます。文字化けや、文字の途中での切り詰めがないか確かめてください'
      : undefined,
  (symbology, value) => {
    const nonAscii = symbology === 'code128' ? NON_ASCII.exec(value) : null;
    return nonAscii === null
      ? undefined
      : `Code 128 に使えない文字です（${nonAscii[0]}）。ASCII の文字だけを使えます`;
  },
  (symbology, value) => {
    const digits = DIGIT_SYMBOLOGIES.get(symbology);
    return digits === undefined || digits.pattern.test(value)
      ? undefined
      : `${digits.name} の値は、数字${digits.length}桁か${digits.length + 1}桁にしてください`;
  },
  (symbology, value) =>
    GS1_SYMBOLOGIES.includes(symbology) && !value.startsWith('(')
      ? 'GS1 の値は (01)04912345678904(17)261231 のように、AI を括弧で囲んで書いてください'
      : undefined,
];

/**
 * 値を bwip-js に渡す種類と文字にする。カスタマバーコード（japanpost）は、ここで符号化した4状態のバーの形を
 * bwip-js の daft で描く（bwip-js の japanpost はチェックディジットを誤ることがあるため。japan-post.ts）。
 *
 * @returns 値がその種類の決まりに合わないときは ok: false と理由
 * @example bwipInputOf('codabar', 'A123A') // { ok: true, bcid: 'rationalizedCodabar', text: 'A123A' }
 */
export function bwipInputOf(symbology: BarcodeSymbology, value: string): BwipInput {
  for (const rule of VALUE_RULES) {
    const problem = rule(symbology, value);
    if (problem !== undefined) {
      return { ok: false, problem };
    }
  }
  if (symbology === 'japanpost') {
    const encoding = encodeJapanPost(value);
    return encoding.ok
      ? { ok: true, bcid: 'daft', text: encoding.bars }
      : { ok: false, problem: encoding.message };
  }
  return { ok: true, bcid: BWIP_NAMES.get(symbology) ?? symbology, text: value };
}
