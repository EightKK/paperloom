import { readFile } from 'node:fs/promises';
import { DEFAULTS } from '@paperloom/core';
import { describe, expect, it } from 'vitest';

/**
 * Java のライブラリの既定値（Defaults.java）が、core の DEFAULTS と同じであることを確かめる。
 * 既定値は DEFAULTS だけに書く決まりだが、Java は TypeScript を読めないので同じ値を写している。
 * 写しがずれると、省略した項目の描き方がブラウザと Java で変わる。
 */
const DEFAULTS_JAVA = new URL(
  '../../packages/pdfbox/src/main/java/dev/paperloom/pdf/definition/Defaults.java',
  import.meta.url,
);

/** fontPt → FONT_PT のように、Java の定数の名前にする。 */
function javaConstantNameOf(key: string): string {
  return key.replace(/([a-z0-9])([A-Z])/g, '$1_$2').toUpperCase();
}

/** Defaults.java の `public static final 型 名前 = 値;` を読む。 */
async function readJavaDefaults(): Promise<ReadonlyMap<string, string>> {
  const source = await readFile(DEFAULTS_JAVA, 'utf8');
  const constants = new Map<string, string>();
  for (const match of source.matchAll(/public static final \w+ (\w+) = ([^;]+);/g)) {
    const [, name, value] = match;
    if (name !== undefined && value !== undefined) constants.set(name, value.trim());
  }
  return constants;
}

/** Java の値の書き方（"gothic"・10・0.2・true）を JavaScript の値にする。 */
function parseJavaLiteral(literal: string): unknown {
  if (literal.startsWith('"')) return JSON.parse(literal);
  if (literal === 'true' || literal === 'false') return literal === 'true';
  return Number(literal);
}

describe('Java の既定値（Defaults.java）', () => {
  it.each(Object.entries(DEFAULTS))('%s は core の DEFAULTS と同じ', async (key, value) => {
    const constants = await readJavaDefaults();
    const literal = constants.get(javaConstantNameOf(key));
    expect(literal, `Defaults.java に ${javaConstantNameOf(key)} がありません`).toBeDefined();
    expect(parseJavaLiteral(literal ?? '')).toBe(value);
  });

  it('Defaults.java には DEFAULTS にない値がない', async () => {
    const constants = await readJavaDefaults();
    const expected = new Set(Object.keys(DEFAULTS).map(javaConstantNameOf));
    expect([...constants.keys()].filter((name) => !expected.has(name))).toEqual([]);
  });
});
