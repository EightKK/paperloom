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

  // 書き間違えたオプション（--lnit など）を黙って無視すると、点検したつもりで点検を飛ばしてしまう。
  it.each([
    [['form.json', '--lnit'], '--lnit'],
    [['form.json', '--json', '--quite'], '--quite'],
    [['--catalog', 'forms/catalog.json', '--help'], '--help'],
  ])('知らないオプション（%j）は使い方の誤りにする', (argv, name) => {
    const parsed = parseValidateArguments(argv);
    expect(parsed.ok).toBe(false);
    expect(parsed.ok ? '' : parsed.message).toContain(name);
  });

  it('帳票定義と印字データより多いファイルは、捨てずに使い方の誤りにする', () => {
    const parsed = parseValidateArguments(['form.json', 'data.json', 'more.json']);
    expect(parsed.ok).toBe(false);
    expect(parsed.ok ? '' : parsed.message).toContain('more.json');
  });

  it('--catalog と帳票定義のファイルを同時に書いたときは、使い方の誤りにする', () => {
    const parsed = parseValidateArguments(['--catalog', 'forms/catalog.json', 'form.json']);
    expect(parsed.ok).toBe(false);
    expect(parsed.ok ? '' : parsed.message).toContain('form.json');
  });

  // 点検の基準だけを書いて --lint を忘れると、点検したつもりで点検を飛ばしてしまう。
  it.each([
    [['form.json', '--dpi', '203', '--monochrome'], '--dpi・--monochrome'],
    [['form.json', '--min-font-pt', '6'], '--min-font-pt'],
    [['--catalog', 'forms/catalog.json', '--monochrome'], '--monochrome'],
  ])('--lint のない点検の基準（%j）は使い方の誤りにする', (argv, names) => {
    const parsed = parseValidateArguments(argv);
    expect(parsed.ok).toBe(false);
    expect(parsed.ok ? '' : parsed.message).toContain(names);
  });
});
