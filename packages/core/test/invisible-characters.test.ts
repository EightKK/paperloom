import { describe, expect, it } from 'vitest';
import { validateDefinition, validateRecords, type FormDefinition } from '../src/index.js';
import { findUnsupportedCharacters } from '../src/validation/font-coverage.js';
import { copy, labelDefinition } from './fixtures.js';

/**
 * 字形を持たない書式の文字（ソフトハイフン・ゼロ幅の文字・方向の制御・異体字セレクタなど）は、
 * ブラウザと Java のどちらも、幅のない何も描かない文字として扱う。書体に字形がなくても見た目は変わらないので、
 * 書体にない文字（data.unsupported_character）として知らせない。
 */

const INVISIBLE = [
  0xad, 0x200b, 0x200c, 0x200d, 0x200e, 0x200f, 0x202a, 0x202e, 0x2060, 0x2064, 0x2066, 0x2069,
  0xfeff, 0xfe00, 0xfe0f, 0xe0100, 0xe01ef,
].map((codePoint) => String.fromCodePoint(codePoint));

/** 範囲のすぐ外の文字。書体 gothic に字形がない。 */
const VISIBLE_NEIGHBORS = [0x2065, 0xe01f0].map((codePoint) => String.fromCodePoint(codePoint));

describe('描かない書式の文字', () => {
  it('書体にない文字として数えない', () => {
    expect(findUnsupportedCharacters('gothic', `A${INVISIBLE.join('')}B`)).toEqual([]);
  });

  it('範囲の外の文字は、これまでどおり書体にない文字として数える', () => {
    expect(findUnsupportedCharacters('gothic', VISIBLE_NEIGHBORS.join(''))).toEqual(
      VISIBLE_NEIGHBORS,
    );
  });

  it('印字データの値に含まれていても data.unsupported_character にしない', () => {
    const definition = validateDefinition(copy(labelDefinition));
    if (!definition.ok) throw new Error('fixture の帳票定義が不正です');
    const codesOf = (code: string): string[] =>
      validateRecords(definition.value as FormDefinition, { values: { code } }).issues.map(
        (issue) => issue.code,
      );
    expect(codesOf(`葛\u{E0100}飾\u200B区`)).not.toContain('data.unsupported_character');
    expect(codesOf('𠮷')).toContain('data.unsupported_character');
  });
});
