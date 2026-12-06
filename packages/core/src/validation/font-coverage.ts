import { FONTS, type FontKey } from '../definition/fonts.js';
import { FONT_COVERAGE } from './font-coverage-data.js';
import { isInvisibleCharacter } from './invisible-characters.js';

/**
 * 書体ごとの字形のある文字（npm run font-coverage が同梱の TTF から作る表）を引く。
 * 書体にない文字は、ブラウザでは端末にある別の書体で描かれ、Java では読み込んだ他の書体から字形を探して描き、
 * どの書体にもなければ描かない（幅だけ空ける）。どちらも見た目が変わる。
 */

/** 一度に知らせる文字の数の上限。長い値でメッセージが読めなくなるのを防ぐ。 */
const MAX_REPORTED_CHARACTERS = 10;

/** 書体の集まりの名前ごとの、範囲の開始と終わりを交互に並べた配列。初めて使うときに作る。 */
const decodedRanges = new Map<string, Int32Array>();

function rangesOf(font: FontKey): Int32Array {
  const name = FONT_COVERAGE.fonts[font];
  const cached = decodedRanges.get(name);
  if (cached !== undefined) {
    return cached;
  }
  const ranges = decodeRanges(FONT_COVERAGE.sets[name]);
  decodedRanges.set(name, ranges);
  return ranges;
}

/** 「前の範囲からの空き.範囲の長さ−1」（36 進）の並びを、範囲の開始と終わりの配列にする。 */
function decodeRanges(encoded: string): Int32Array {
  const tokens = encoded.split(',');
  const ranges = new Int32Array(tokens.length * 2);
  let previousEnd = -1;
  tokens.forEach((token, index) => {
    const [gap = '0', length = '0'] = token.split('.');
    const start = previousEnd + 1 + parseInt(gap, 36);
    previousEnd = start + parseInt(length, 36);
    ranges[index * 2] = start;
    ranges[index * 2 + 1] = previousEnd;
  });
  return ranges;
}

/** 書体に、その文字の字形があるか（二分探索）。 */
export function hasGlyph(font: FontKey, codePoint: number): boolean {
  const ranges = rangesOf(font);
  let low = 0;
  let high = ranges.length / 2 - 1;
  while (low <= high) {
    const middle = (low + high) >> 1;
    if (codePoint < (ranges[middle * 2] ?? 0)) high = middle - 1;
    else if (codePoint > (ranges[middle * 2 + 1] ?? 0)) low = middle + 1;
    else return true;
  }
  return false;
}

/** 制御文字（改行・タブなど）と書式の文字（ゼロ幅スペースなど）。字形を描かないので調べない。 */
function isNotDrawn(codePoint: number): boolean {
  return codePoint < 0x20 || codePoint === 0x7f || isInvisibleCharacter(codePoint);
}

/**
 * 文字列のうち、書体にない文字（重複を除いた、出てきた順）。
 *
 * @example findUnsupportedCharacters('gothic', '𠮷田') // ['𠮷']
 */
export function findUnsupportedCharacters(font: FontKey, text: string): string[] {
  const found = new Set<string>();
  for (const character of text) {
    const codePoint = character.codePointAt(0) ?? 0;
    if (!isNotDrawn(codePoint) && !hasGlyph(font, codePoint)) found.add(character);
  }
  return [...found];
}

/** 「𠮷」（U+20BB7）は書体 gothic（BIZ UDGothic）にありません、の形の説明。 */
export function describeUnsupportedCharacters(
  font: FontKey,
  characters: readonly string[],
): string {
  const listed = characters
    .slice(0, MAX_REPORTED_CHARACTERS)
    .map((character) => `「${character}」（${codePointLabelOf(character)}）`)
    .join('');
  const more =
    characters.length > MAX_REPORTED_CHARACTERS
      ? ` ほか ${characters.length - MAX_REPORTED_CHARACTERS} 文字`
      : '';
  return `${listed}${more}は書体 ${font}（${FONTS[font].family}）にありません`;
}

function codePointLabelOf(character: string): string {
  return `U+${(character.codePointAt(0) ?? 0).toString(16).toUpperCase().padStart(4, '0')}`;
}
