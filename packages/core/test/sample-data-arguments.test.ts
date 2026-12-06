import { describe, expect, it } from 'vitest';
import { parseSampleDataArguments } from '../src/cli/sample-data-arguments.js';

describe('parseSampleDataArguments', () => {
  it('--out を省くと、帳票定義と基の印字データを順に受け取り、標準出力に書く', () => {
    expect(parseSampleDataArguments(['form.json', 'base.json'])).toEqual({
      ok: true,
      value: { definitionFile: 'form.json', baseFile: 'base.json', outFile: undefined },
    });
    expect(parseSampleDataArguments(['form.json'])).toEqual({
      ok: true,
      value: { definitionFile: 'form.json', baseFile: undefined, outFile: undefined },
    });
  });

  it('--out の次の値は出力のファイルとして扱い、帳票定義に数えない（前にも後ろにも書ける）', () => {
    const expected = {
      ok: true,
      value: { definitionFile: 'form.json', baseFile: 'base.json', outFile: 'worst.json' },
    };
    expect(parseSampleDataArguments(['form.json', 'base.json', '--out', 'worst.json'])).toEqual(
      expected,
    );
    expect(parseSampleDataArguments(['--out', 'worst.json', 'form.json', 'base.json'])).toEqual(
      expected,
    );
  });

  it.each([
    [[]],
    [['--out', 'worst.json']],
    [['form.json', '--out']],
    [['form.json', '--out', '--json']],
  ])('帳票定義がない、--out の値がないときは使い方の誤り（%j）', (argv) => {
    const parsed = parseSampleDataArguments(argv);
    expect(parsed.ok).toBe(false);
    expect(parsed.ok ? '' : parsed.message).not.toBe('');
  });
});
