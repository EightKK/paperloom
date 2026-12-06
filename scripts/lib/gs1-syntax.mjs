// bwip-js が使う BWIPP（barcode.ps）の gs1process から、GS1 の AI の規則の表を取り出す。
// Java のライブラリ（packages/pdfbox）は、この表で GS1 の値を確かめる。規則を Java に書き写さずに同じ表を使うのは、
// ブラウザ（bwip-js）と Java で、受け付ける値をそろえるため。
//
// 表は PostScript の辞書で書かれている。表の範囲（/gs1syntax から /init の前まで）だけを、小さな PostScript の
// 解釈器（postscript-definitions.mjs）で読む。表の書き方が変わって読めないときは、違う表を黙って作らずに例外にする。
import { readFile } from 'node:fs/promises';
import { createRequire } from 'node:module';
import { dirname, join } from 'node:path';
import { readPostScriptDefinitions } from './postscript-definitions.mjs';

/** 生成した表の置き場所。Java のライブラリの jar に入る。 */
export const GS1_SYNTAX_FILE = new URL(
  '../../packages/pdfbox/src/main/resources/dev/paperloom/pdf/barcode/gs1-syntax.json',
  import.meta.url,
);

const DESCRIPTION =
  'GS1 の AI の規則。bwip-js の barcode.ps（BWIPP の gs1process）から npm run gs1-syntax で生成した。手で編集しない。' +
  'Digital Link（URI）だけで使う dlpkey・dlattr は、括弧で書いた値では使わないので含めない';

/**
 * @typedef {object} Gs1Rule AI の規則
 * @property {Record<string, unknown>[]} parts 値の部分ごとの規則（cset・min・max・opt・linters）
 * @property {unknown[]} [ex] 一緒に使えない AI
 * @property {unknown[]} [req] 一緒に必要な AI
 */

/**
 * @typedef {object} Gs1Syntax AI の規則の表（gs1-syntax.json の中身）
 * @property {string} description 表の説明
 * @property {{ bwipJs: string, bwipp: string }} source 表を作った bwip-js と BWIPP の版
 * @property {Record<string, string>} characterSets 文字の集合（名前 → 位置の順の文字）
 * @property {Record<string, unknown[]>} codeLists コードの一覧（名前 → コード）
 * @property {unknown[]} fixedLengthPrefixes 長さの決まった AI の先頭2桁
 * @property {Record<string, Gs1Rule>} ais AI ごとの規則
 */

/**
 * AI ごとの規則の項目。Java が確かめるのは parts と、あれば ex（一緒に使えない AI）・req（必要な AI）。
 *
 * @type {readonly ('ex' | 'req')[]}
 */
const OPTIONAL_RULE_KEYS = ['ex', 'req'];
const DIGITAL_LINK_KEYS = ['dlpkey', 'dlattr'];
const PART_KEYS = ['cset', 'min', 'max', 'opt', 'linters'];

/**
 * barcode.ps の文字列から、Java が読む AI の規則の表を作る。
 *
 * @param {string} barcodePs bwip-js の barcode.ps の中身
 * @param {string} bwipJsVersion bwip-js の版（表に書き込む）
 * @returns {Gs1Syntax} 表（gs1-syntax.json の中身）
 * @throws {Error} 表の書き方が想定と違うとき
 * @example buildGs1Syntax(await readFile('node_modules/bwip-js/barcode.ps', 'utf8'), '4.11.4')
 */
export function buildGs1Syntax(barcodePs, bwipJsVersion) {
  const definitions = readPostScriptDefinitions(syntaxSection(barcodePs));
  /** @type {Gs1Syntax} */
  const syntax = {
    description: DESCRIPTION,
    source: { bwipJs: bwipJsVersion, bwipp: bwippVersion(barcodePs) },
    characterSets: {},
    codeLists: {},
    fixedLengthPrefixes: [],
    ais: {},
  };
  for (const [name, value] of definitions) {
    if (name === 'gs1syntax') syntax.ais = rulesOf(value);
    else if (name === 'aifixed') syntax.fixedLengthPrefixes = codeListOf(name, value);
    else if (name.startsWith('cset')) syntax.characterSets[name] = characterSetOf(name, value);
    else syntax.codeLists[name] = codeListOf(name, value);
  }
  return syntax;
}

/**
 * 表を JSON の文字列にする。AI・文字の集合・コードの一覧は1件を1行にして、bwip-js を上げたときの差分を読みやすくする。
 *
 * @param {Gs1Syntax} syntax 表
 * @returns {string} gs1-syntax.json の中身
 */
export function formatGs1Syntax(syntax) {
  return `${stringify(syntax, 0, 2)}\n`;
}

/**
 * core が使う bwip-js の barcode.ps と版。core の描画と同じ版の表にするため、core から見た bwip-js を読む。
 *
 * @returns {Promise<{ barcodePs: string, version: string }>} barcode.ps の中身と bwip-js の版
 */
export async function readBwipJs() {
  const require = createRequire(new URL('../../packages/core/package.json', import.meta.url));
  const directory = join(dirname(require.resolve('bwip-js')), '..');
  const { version } = JSON.parse(await readFile(join(directory, 'package.json'), 'utf8'));
  return { barcodePs: await readFile(join(directory, 'barcode.ps'), 'utf8'), version };
}

/**
 * @param {string} barcodePs barcode.ps の中身
 * @returns {string} AI の表の範囲（/gs1syntax から /init の前まで）
 */
function syntaxSection(barcodePs) {
  const resource = barcodePs.indexOf('%%BeginResource: uk.co.terryburton.bwipp gs1process ');
  const start = barcodePs.indexOf('/gs1syntax <<', resource);
  const end = barcodePs.indexOf('/init {', start);
  if (resource < 0 || start < 0 || end < 0) {
    throw new Error('barcode.ps に gs1process の AI の表（/gs1syntax）が見つかりません');
  }
  return barcodePs.slice(start, end);
}

/**
 * @param {string} barcodePs barcode.ps の中身
 * @returns {string} BWIPP の版
 */
function bwippVersion(barcodePs) {
  const version = /^% Barcode Writer in Pure PostScript - Version (\S+)/m.exec(barcodePs)?.[1];
  if (version === undefined) throw new Error('barcode.ps に BWIPP の版が見つかりません');
  return version;
}

/**
 * @param {unknown} table AI の表（AI → 規則の辞書）
 * @returns {Record<string, Gs1Rule>} AI ごとの規則（AI の順）
 */
function rulesOf(table) {
  assertDictionary(table, 'AI の表（gs1syntax）');
  /** @type {Record<string, Gs1Rule>} */
  const rules = {};
  for (const ai of [...table.keys()].map((key) => aiOf(key)).sort()) {
    rules[ai] = ruleOf(ai, table.get(ai));
  }
  return rules;
}

/**
 * @param {unknown} key AI の表のキー
 * @returns {string} AI
 * @throws {Error} 文字列でないとき（AI は (01) のように文字列で書く）
 */
function aiOf(key) {
  if (typeof key !== 'string') throw new Error(`AI の表のキーが文字列ではありません：${key}`);
  return key;
}

/**
 * @param {string} ai AI
 * @param {unknown} entry 表の AI の項目
 * @returns {Gs1Rule} AI の規則
 */
function ruleOf(ai, entry) {
  checkKeys(entry, ['parts'], [...OPTIONAL_RULE_KEYS, ...DIGITAL_LINK_KEYS], `AI (${ai})`);
  const parts = arrayOf(entry.get('parts'), `AI (${ai}) の parts`);
  /** @type {Gs1Rule} */
  const rule = { parts: parts.map((part) => partOf(ai, part)) };
  for (const key of OPTIONAL_RULE_KEYS) {
    if (entry.has(key)) rule[key] = arrayOf(entry.get(key), `AI (${ai}) の ${key}`);
  }
  return rule;
}

/**
 * @param {string} ai AI
 * @param {unknown} part 表の parts の1つ
 * @returns {Record<string, unknown>} 値の部分の規則
 */
function partOf(ai, part) {
  checkKeys(part, PART_KEYS, [], `AI (${ai}) の parts`);
  return Object.fromEntries(PART_KEYS.map((key) => [key, part.get(key)]));
}

/**
 * 必ずある項目がない・知らない項目があるときは例外にする。BWIPP が検査を足したり変えたりしたことに気づくため。
 *
 * @param {unknown} dictionary 確かめる値
 * @param {readonly unknown[]} required 必ずある項目
 * @param {readonly unknown[]} optional なくてもよい項目
 * @param {string} where 誤りの説明に使う場所
 * @returns {asserts dictionary is Map<unknown, unknown>}
 */
function checkKeys(dictionary, required, optional, where) {
  assertDictionary(dictionary, where);
  const missing = required.filter((key) => !dictionary.has(key));
  const unknown = [...dictionary.keys()].filter(
    (key) => !required.includes(key) && !optional.includes(key),
  );
  if (missing.length > 0 || unknown.length > 0) {
    throw new Error(`${where} の項目が想定と違います（ない: ${missing}、知らない: ${unknown}）`);
  }
}

/**
 * @param {unknown} value 確かめる値
 * @param {string} where 誤りの説明に使う場所
 * @returns {asserts value is Map<unknown, unknown>}
 */
function assertDictionary(value, where) {
  if (!(value instanceof Map)) throw new Error(`${where} が辞書ではありません`);
}

/**
 * @param {unknown} value 確かめる値
 * @param {string} where 誤りの説明に使う場所
 * @returns {unknown[]} 配列
 */
function arrayOf(value, where) {
  if (!Array.isArray(value)) throw new Error(`${where} が配列ではありません`);
  return value;
}

/**
 * 文字の集合（文字コード → 位置の辞書）を、位置の順の文字列にする。
 *
 * @param {string} name 文字の集合の名前
 * @param {unknown} dictionary 表の文字の集合
 * @returns {string} 位置の順の文字
 */
function characterSetOf(name, dictionary) {
  assertDictionary(dictionary, `文字の集合 ${name}`);
  /** @type {string[]} */
  const characters = [];
  for (const [code, index] of dictionary) {
    if (typeof code !== 'number' || typeof index !== 'number') {
      throw new Error(`文字の集合 ${name} の形が想定と違います`);
    }
    characters[index] = String.fromCharCode(code);
  }
  return characters.join('');
}

/**
 * コードの一覧（{dup} forall で作る、キーと値が同じ辞書）を、キーの配列にする。
 *
 * @param {string} name コードの一覧の名前
 * @param {unknown} dictionary 表のコードの一覧
 * @returns {unknown[]} コード
 */
function codeListOf(name, dictionary) {
  if (!(dictionary instanceof Map) || [...dictionary].some(([key, value]) => key !== value)) {
    throw new Error(`コードの一覧 ${name} の形が想定と違います`);
  }
  return [...dictionary.keys()];
}

/**
 * depth の深さまでは1項目を1行に、それより深いところは1行に書く。
 *
 * @param {unknown} value 書く値
 * @param {number} indent 今の字下げ（空白の数）
 * @param {number} depth 1項目を1行にする残りの深さ
 * @returns {string} JSON の文字列
 */
function stringify(value, indent, depth) {
  if (depth === 0 || value === null || typeof value !== 'object') return JSON.stringify(value);
  /** @type {[string | undefined, unknown][]} */
  const entries = Array.isArray(value)
    ? value.map((item) => [undefined, item])
    : entriesInOrder(value);
  if (entries.length === 0) return JSON.stringify(value);
  const inner = ' '.repeat(indent + 2);
  const lines = entries.map(
    ([key, item]) =>
      `${inner}${key === undefined ? '' : `${JSON.stringify(key)}: `}${stringify(item, indent + 2, depth - 1)}`,
  );
  const [open, close] = Array.isArray(value) ? ['[', ']'] : ['{', '}'];
  return `${open}\n${lines.join(',\n')}\n${' '.repeat(indent)}${close}`;
}

/**
 * オブジェクトの項目の並び。JavaScript のオブジェクトは整数に見えるキー（10 など）を先に並べ、00 などを後ろに回すので、
 * キーがすべて AI（数字の文字列）のときは文字列の順に並べ直す。
 *
 * @param {object} object オブジェクト
 * @returns {[string, unknown][]} 項目の並び
 */
function entriesInOrder(object) {
  /** @type {[string, unknown][]} */
  const entries = Object.entries(object);
  if (!entries.every(([key]) => /^\d+$/.test(key))) return entries;
  return entries.sort(([left], [right]) => (left < right ? -1 : 1));
}
