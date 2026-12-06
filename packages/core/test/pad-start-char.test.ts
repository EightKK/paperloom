import { describe, expect, it } from 'vitest';
import { buildJsonSchemas, validateDefinition } from '../src/index.js';
import { copy, labelDefinition } from './fixtures.js';
import { issueSummaryOf } from './helpers.js';

/**
 * 文字の書式の padStart.char は、ちょうど1文字。JavaScript は文字の長さを UTF-16 の単位で数え、
 * Java の検証（JSON Schema）はコードポイントで数えるため、𠮷 のようなサロゲートペアの文字は
 * Java だけが受け付けていた。どちらでも同じ結果になるよう、サロゲートを除く BMP の1文字に限る。
 */

function issuesWithChar(char: string): string[] {
  const definition = copy(labelDefinition) as Record<string, any>;
  definition.formats = { code: { type: 'text', padStart: { length: 8, char } } };
  return issueSummaryOf(validateDefinition(definition).issues);
}

/** 生成した JSON Schema の padStart.char の pattern。 */
function charPattern(): string {
  const schema = buildJsonSchemas()['form-definition.schema.json'] as {
    $defs: Record<string, { oneOf?: { properties?: Record<string, any> }[] }>;
  };
  const textFormat = (schema.$defs.PaperloomValueFormat?.oneOf ?? []).find(
    (branch) => branch.properties?.type?.const === 'text',
  );
  return textFormat?.properties?.padStart?.properties?.char?.pattern;
}

const ACCEPTED = ['0', ' ', '*', '＊', '〇'];
const REJECTED = ['𠮷', '😀', '\uD842', '00', ''];

describe('padStart.char', () => {
  it.each(ACCEPTED)('「%s」を書ける', (char) => {
    expect(issuesWithChar(char)).toEqual([]);
  });

  it.each(REJECTED)('「%s」は書けない', (char) => {
    const issues = issuesWithChar(char);
    expect(issues.length).toBeGreaterThan(0);
    expect(new Set(issues)).toEqual(new Set(['schema.invalid /formats/code/padStart/char']));
  });

  it('JSON Schema の pattern も、UTF-16 の単位（JavaScript）とコードポイント（Java）の両方で同じ結果になる', () => {
    const pattern = charPattern();
    expect(pattern).toBeDefined();
    for (const flags of ['', 'u']) {
      const regex = new RegExp(pattern, flags);
      expect(ACCEPTED.filter((char) => regex.test(char))).toEqual(ACCEPTED);
      expect(REJECTED.filter((char) => regex.test(char))).toEqual([]);
    }
  });
});
