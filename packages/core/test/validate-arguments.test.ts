import { describe, expect, it } from 'vitest';
import { parseValidateArguments } from '../src/cli/validate-arguments.js';

describe('parseValidateArguments', () => {
  it('帳票定義と印字データのファイルを順に受け取る', () => {
    expect(parseValidateArguments(['form.json', 'data.json', '--json'])).toEqual({
      ok: true,
      value: {
        catalogFile: undefined,
        files: ['form.json', 'data.json'],
        asJson: true,
        isQuiet: false,
        lint: undefined,
      },
    });
  });

  it('--catalog の次の値はカタログのファイルとして扱う', () => {
    expect(parseValidateArguments(['--quiet', '--catalog', 'forms/catalog.json'])).toEqual({
      ok: true,
      value: {
        catalogFile: 'forms/catalog.json',
        files: [],
        asJson: false,
        isQuiet: true,
        lint: undefined,
      },
    });
  });

  it('--lint の基準（--dpi・--min-font-pt）を数として受け取る', () => {
    const parsed = parseValidateArguments([
      'form.json',
      '--lint',
      '--dpi',
      '203',
      '--min-font-pt',
      '6.5',
      '--monochrome',
    ]);
    expect(parsed.ok && parsed.value.lint).toEqual({
      dpi: 203,
      minFontPt: 6.5,
      isMonochrome: true,
    });
  });

  it.each([
    ['--dpi', 'abc'],
    ['--dpi', '0'],
    ['--dpi', '-203'],
    ['--dpi', 'Infinity'],
    ['--min-font-pt', 'NaN'],
    ['--min-font-pt', ''],
    ['--min-font-pt', '-1'],
  ])('%s %j は、正の数でないので使い方の誤りにする', (name, value) => {
    const parsed = parseValidateArguments(['form.json', '--lint', name, value]);
    expect(parsed.ok).toBe(false);
    expect(parsed.ok ? '' : parsed.message).toContain(name);
  });

  it.each([
    [['form.json', '--lint', '--dpi']],
    [['form.json', '--lint', '--dpi', '--monochrome']],
    [['--catalog']],
    [['--catalog', '--json']],
  ])('値を取るオプションの値がない（%j）ときは、使い方の誤りにする', (argv) => {
    const parsed = parseValidateArguments(argv);
    expect(parsed.ok).toBe(false);
    expect(parsed.ok ? '' : parsed.message).toContain('値がありません');
  });
});
