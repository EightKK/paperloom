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

/** AI ごとの規則の項目。Java が確かめるのは parts と、あれば ex（一緒に使えない AI）・req（必要な AI）。 */
const OPTIONAL_RULE_KEYS = ['ex', 'req'];
const DIGITAL_LINK_KEYS = ['dlpkey', 'dlattr'];
const PART_KEYS = ['cset', 'min', 'max', 'opt', 'linters'];

/**
 * barcode.ps の文字列から、Java が読む AI の規則の表を作る。
 *
 * @param {string} barcodePs bwip-js の barcode.ps の中身
 * @param {string} bwipJsVersion bwip-js の版（表に書き込む）
 * @returns 表（gs1-syntax.json の中身）
 * @example buildGs1Syntax(await readFile('node_modules/bwip-js/barcode.ps', 'utf8'), '4.11.4')
 */
export function buildGs1Syntax(barcodePs, bwipJsVersion) {
  const definitions = readPostScriptDefinitions(syntaxSection(barcodePs));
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
 */
export function formatGs1Syntax(syntax) {
  return `${stringify(syntax, 0, 2)}\n`;
}

/** core が使う bwip-js の barcode.ps と版。core の描画と同じ版の表にするため、core から見た bwip-js を読む。 */
export async function readBwipJs() {
  const require = createRequire(new URL('../../packages/core/package.json', import.meta.url));
  const directory = join(dirname(require.resolve('bwip-js')), '..');
  const { version } = JSON.parse(await readFile(join(directory, 'package.json'), 'utf8'));
  return { barcodePs: await readFile(join(directory, 'barcode.ps'), 'utf8'), version };
}

function syntaxSection(barcodePs) {
  const resource = barcodePs.indexOf('%%BeginResource: uk.co.terryburton.bwipp gs1process ');
  const start = barcodePs.indexOf('/gs1syntax <<', resource);
  const end = barcodePs.indexOf('/init {', start);
  if (resource < 0 || start < 0 || end < 0) {
    throw new Error('barcode.ps に gs1process の AI の表（/gs1syntax）が見つかりません');
  }
  return barcodePs.slice(start, end);
}

function bwippVersion(barcodePs) {
  const match = /^% Barcode Writer in Pure PostScript - Version (\S+)/m.exec(barcodePs);
  if (match === null) throw new Error('barcode.ps に BWIPP の版が見つかりません');
  return match[1];
}

function rulesOf(table) {
  const rules = {};
  for (const ai of [...table.keys()].sort()) rules[ai] = ruleOf(ai, table.get(ai));
  return rules;
}

function ruleOf(ai, entry) {
  checkKeys(entry, ['parts'], [...OPTIONAL_RULE_KEYS, ...DIGITAL_LINK_KEYS], `AI (${ai})`);
  const rule = { parts: entry.get('parts').map((part) => partOf(ai, part)) };
  for (const key of OPTIONAL_RULE_KEYS) {
    if (entry.has(key)) rule[key] = entry.get(key);
  }
  return rule;
}

function partOf(ai, part) {
  checkKeys(part, PART_KEYS, [], `AI (${ai}) の parts`);
  return Object.fromEntries(PART_KEYS.map((key) => [key, part.get(key)]));
}

/** 必ずある項目がない・知らない項目があるときは例外にする。BWIPP が検査を足したり変えたりしたことに気づくため。 */
function checkKeys(dictionary, required, optional, where) {
  if (!(dictionary instanceof Map)) throw new Error(`${where} が辞書ではありません`);
  const missing = required.filter((key) => !dictionary.has(key));
  const unknown = [...dictionary.keys()].filter(
    (key) => !required.includes(key) && !optional.includes(key),
  );
  if (missing.length > 0 || unknown.length > 0) {
    throw new Error(`${where} の項目が想定と違います（ない: ${missing}、知らない: ${unknown}）`);
  }
}

/** 文字の集合（文字コード → 位置の辞書）を、位置の順の文字列にする。 */
function characterSetOf(name, dictionary) {
  const characters = [];
  for (const [code, index] of dictionary) {
    if (typeof code !== 'number' || typeof index !== 'number') {
      throw new Error(`文字の集合 ${name} の形が想定と違います`);
    }
    characters[index] = String.fromCharCode(code);
  }
  return characters.join('');
}

/** コードの一覧（{dup} forall で作る、キーと値が同じ辞書）を、キーの配列にする。 */
function codeListOf(name, dictionary) {
  if (!(dictionary instanceof Map) || [...dictionary].some(([key, value]) => key !== value)) {
    throw new Error(`コードの一覧 ${name} の形が想定と違います`);
  }
  return [...dictionary.keys()];
}

/** depth の深さまでは1項目を1行に、それより深いところは1行に書く。 */
function stringify(value, indent, depth) {
  if (depth === 0 || value === null || typeof value !== 'object') return JSON.stringify(value);
  const isArray = Array.isArray(value);
  const entries = isArray ? value.map((item) => [undefined, item]) : entriesInOrder(value);
  if (entries.length === 0) return JSON.stringify(value);
  const inner = ' '.repeat(indent + 2);
  const lines = entries.map(
    ([key, item]) =>
      `${inner}${key === undefined ? '' : `${JSON.stringify(key)}: `}${stringify(item, indent + 2, depth - 1)}`,
  );
  const [open, close] = isArray ? ['[', ']'] : ['{', '}'];
  return `${open}\n${lines.join(',\n')}\n${' '.repeat(indent)}${close}`;
}

/**
 * オブジェクトの項目の並び。JavaScript のオブジェクトは整数に見えるキー（10 など）を先に並べ、00 などを後ろに回すので、
 * キーがすべて AI（数字の文字列）のときは文字列の順に並べ直す。
 */
function entriesInOrder(object) {
  const entries = Object.entries(object);
  if (!entries.every(([key]) => /^\d+$/.test(key))) return entries;
  return entries.sort(([left], [right]) => (left < right ? -1 : 1));
}
