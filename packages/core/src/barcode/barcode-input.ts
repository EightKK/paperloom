import { encodeDataMatrix } from './data-matrix/encode-data-matrix.js';
import { encodeJapanPost } from './japan-post.js';
// 型だけの読み込みなので、render-barcode.ts との間で実行時の循環にはならない。
import type { BarcodeSymbology } from './render-barcode.js';

/**
 * バーコードの値を、bwip-js に渡す種類と文字にする。bwip-js が受け付けてしまう値や、bwip-js の例外の理由が
 * 分かりにくい値は、Java の描画（packages/pdfbox）と同じ決まりで先に断る（ブラウザだけが、読み取れない・
 * 中身の欠けたバーコードを描くのを防ぐ）。
 */

export type BwipInput =
  | {
      readonly ok: true;
      readonly bcid: string;
      readonly text: string;
      /** text が値でなく、符号化を済ませたコード語（^066^067 の形）か。 */
      readonly raw?: boolean;
    }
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
  /** 数字の間に空白を書けるか（空白は読み飛ばす）。 */
  readonly allowsSpaces?: boolean;
}

/**
 * 数字だけで書く種類。チェックディジットを除いた桁数か、付けた桁数の数字だけを受け付ける。bwip-js は空白の後の
 * アドオン（4901234567894 12）も受け付けるが、Java は描かないので断る。チェックディジットの誤りも、bwip-js の理由は
 * 英語なので、Java の描画（Ean13.java・Itf14.java）と同じ文言で先に断る。
 */
const DIGIT_SYMBOLOGIES: ReadonlyMap<BarcodeSymbology, DigitRule> = new Map([
  ['ean13', { name: 'EAN-13', length: 12, pattern: /^[0-9]{12,13}$/ }],
  ['upca', { name: 'UPC-A', length: 11, pattern: /^[0-9]{11,12}$/ }],
  ['ean8', { name: 'EAN-8', length: 7, pattern: /^[0-9]{7,8}$/ }],
  ['itf14', { name: 'ITF-14', length: 13, pattern: /^[0-9]{13,14}$/, allowsSpaces: true }],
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

/** 1次元バーコードの値の長さの上限。bwip-js の上限と同じで、これより長いものは印刷しても読み取れる幅にならない。 */
const MAX_LINEAR_LENGTH = 500;

/** 長さの上限のある種類と、理由に書く名前。ほかの1次元の種類は桁数が決まっている。 */
const LENGTH_LIMITED: ReadonlyMap<BarcodeSymbology, string> = new Map([
  ['code128', 'Code 128'],
  ['code39', 'Code 39'],
  ['codabar', 'NW-7'],
  ['gs1-128', 'GS1-128'],
]);

/**
 * GS1-128 の長さを数えるときに、AI 1つごとに足す文字数。bwip-js は AI の括弧（2文字）を除き、区切りの FNC1 を
 * 5文字に数えて上限と比べる。FNC1 の数は AI の数を超えないので、差の3文字を足して数えれば bwip-js の上限を超えない。
 */
const GS1_EXTRA_LENGTH_PER_AI = 3;

/**
 * Code 39 に使える文字（スタート・ストップ文字の * を除く）。bwip-js はほかの文字を英語の例外で断るので、
 * Java の描画（Code39.java）と同じ文言で先に断る。
 */
const CODE39_CHARACTERS = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-. $/+%';

/** NW-7 のスタート・ストップ文字。値の最初と最後にだけ置ける。 */
const CODABAR_START_STOP = 'ABCD';
/** NW-7 のスタート・ストップ文字の間に使える文字（Codabar.java と同じ）。 */
const CODABAR_CHARACTERS = '0123456789-$:/.+';

/** 値の中で、allowed にない最初の文字（𠮷 のような文字は片割れでなく全体）。すべて使えれば undefined。 */
function firstCharacterNotIn(value: string, allowed: string): string | undefined {
  return Array.from(value).find((character) => !allowed.includes(character));
}

/** 長すぎる値。bwip-js の理由は英語なので、Java の描画（BarcodeLength.java）と同じ文言で先に断る。 */
function lengthProblem(symbology: BarcodeSymbology, value: string): string | undefined {
  const name = LENGTH_LIMITED.get(symbology);
  if (name === undefined) {
    return undefined;
  }
  const isGs1 = symbology === 'gs1-128';
  const length =
    value.length + (isGs1 ? (value.split('(').length - 1) * GS1_EXTRA_LENGTH_PER_AI : 0);
  const counting = isGs1 ? `AI 1つごとに ${GS1_EXTRA_LENGTH_PER_AI} 文字を加えて数えて ` : '';
  return length > MAX_LINEAR_LENGTH
    ? `${name} の値が長すぎます（${counting}${length} 文字。上限は ${MAX_LINEAR_LENGTH} 文字）`
    : undefined;
}

function code39Problem(value: string): string | undefined {
  const invalid = firstCharacterNotIn(value, CODE39_CHARACTERS);
  return invalid === undefined
    ? undefined
    : `Code 39 に使えない文字です（${invalid}）。数字・英大文字・- . 空白 $ / + % を使えます`;
}

function codabarProblem(value: string): string | undefined {
  const characters = Array.from(value);
  const [first] = characters;
  const last = characters.at(-1);
  const isStartStop = (character: string | undefined): boolean =>
    character !== undefined && character.length === 1 && CODABAR_START_STOP.includes(character);
  if (characters.length < 2 || !isStartStop(first) || !isStartStop(last)) {
    return 'NW-7 の値は、前後にスタート・ストップ文字（A・B・C・D）を付けてください（例：A123456A）';
  }
  const invalid = firstCharacterNotIn(characters.slice(1, -1).join(''), CODABAR_CHARACTERS);
  return invalid === undefined
    ? undefined
    : `NW-7 に使えない文字です（${invalid}）。数字と - $ : / . + を使えます`;
}

function digitProblem(symbology: BarcodeSymbology, value: string): string | undefined {
  const rule = DIGIT_SYMBOLOGIES.get(symbology);
  if (rule === undefined) {
    return undefined;
  }
  const digits = rule.allowsSpaces === true ? value.replaceAll(' ', '') : value;
  if (!rule.pattern.test(digits)) {
    return `${rule.name} の値は、数字${rule.length}桁か${rule.length + 1}桁にしてください`;
  }
  const expected = checkDigitOf(digits.slice(0, rule.length));
  return digits.length === rule.length || digits.endsWith(expected)
    ? undefined
    : `${rule.name} のチェックディジットが合いません（正しくは ${expected}）`;
}

/** GS1 のモジュラス10のチェックディジット。右端から奇数番目の数字に3を掛けて足す。 */
function checkDigitOf(digits: string): string {
  const sum = Array.from(digits)
    .reverse()
    .reduce((total, digit, index) => total + Number(digit) * (index % 2 === 0 ? 3 : 1), 0);
  return String((10 - (sum % 10)) % 10);
}

type ValueRule = (symbology: BarcodeSymbology, value: string) => string | undefined;

const VALUE_RULES: readonly ValueRule[] = [
  (_, value) =>
    LONE_SURROGATE.test(value)
      ? '対になっていないサロゲート（文字の片割れ）を含んでいます。文字化けや、文字の途中での切り詰めがないか確かめてください'
      : undefined,
  lengthProblem,
  (symbology, value) => {
    const nonAscii = symbology === 'code128' ? NON_ASCII.exec(value) : null;
    return nonAscii === null
      ? undefined
      : `Code 128 に使えない文字です（${nonAscii[0]}）。ASCII の文字だけを使えます`;
  },
  (symbology, value) => (symbology === 'code39' ? code39Problem(value) : undefined),
  (symbology, value) => (symbology === 'codabar' ? codabarProblem(value) : undefined),
  digitProblem,
  (symbology, value) =>
    GS1_SYMBOLOGIES.includes(symbology) && !value.startsWith('(')
      ? 'GS1 の値は (01)04912345678904(17)261231 のように、AI を括弧で囲んで書いてください'
      : undefined,
];

/**
 * 値を bwip-js に渡す種類と文字にする。カスタマバーコード（japanpost）は、ここで符号化した4状態のバーの形を
 * bwip-js の daft で描く（bwip-js の japanpost はチェックディジットを誤ることがあるため。japan-post.ts）。
 * datamatrix も、ここで作ったコード語を渡す（bwip-js の符号化は、読み取れない図柄を作ることがあるため。
 * data-matrix/encode-data-matrix.ts）。gs1-datamatrix は bwip-js の符号化のままにする。誤るのは Base256 に切り替えたときで、
 * Base256 は ASCII 以外の文字（GS1 の値には使えない）があるときにしか選ばれないため。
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
  if (symbology === 'datamatrix') {
    const encoding = encodeDataMatrix(value);
    return encoding.ok
      ? { ok: true, bcid: 'datamatrix', text: rawTextOf(encoding.codewords), raw: true }
      : { ok: false, problem: encoding.message };
  }
  return { ok: true, bcid: BWIP_NAMES.get(symbology) ?? symbology, text: value };
}

/** コード語を、bwip-js の raw の書き方（3桁の数字の前に ^）にする。 */
function rawTextOf(codewords: readonly number[]): string {
  return codewords.map((codeword) => `^${String(codeword).padStart(3, '0')}`).join('');
}
