import { describe, expect, it } from 'vitest';
import { parseGenerateTypesArguments } from '../src/cli/generate-types-arguments.js';
import { generateJavaRecord, validateDefinition } from '../src/index.js';
import { labelDefinition } from './fixtures.js';

describe('parseGenerateTypesArguments', () => {
  it('帳票定義だけなら、TypeScript の型を標準出力に書く', () => {
    expect(parseGenerateTypesArguments(['form.json'])).toEqual({
      ok: true,
      value: {
        definitionFile: 'form.json',
        tsFile: undefined,
        javaFile: undefined,
        packageName: undefined,
      },
    });
  });

  it('--ts・--java・--package の値を受け取る（帳票定義の前にも後ろにも書ける）', () => {
    const expected = {
      ok: true,
      value: {
        definitionFile: 'form.json',
        tsFile: 'out.ts',
        javaFile: 'FormData.java',
        packageName: 'com.example.forms',
      },
    };
    expect(
      parseGenerateTypesArguments([
        'form.json',
        '--ts',
        'out.ts',
        '--java',
        'FormData.java',
        '--package',
        'com.example.forms',
      ]),
    ).toEqual(expected);
    expect(
      parseGenerateTypesArguments([
        '--package',
        'com.example.forms',
        '--java',
        'FormData.java',
        '--ts',
        'out.ts',
        'form.json',
      ]),
    ).toEqual(expected);
  });

  it.each([
    [[], '帳票定義'],
    [['--ts', 'out.ts'], '帳票定義'],
    [['form.json', '--ts'], '--ts'],
    [['form.json', '--ts', '--java', 'A.java', '--package', 'a'], '--ts'],
    [['form.json', '--java'], '--java'],
    [['form.json', '--java', '--package', 'a'], '--java'],
    [['form.json', '--java', 'A.java'], '--package'],
    [['form.json', '--java', 'A.java', '--package'], '--package'],
  ])('値の書き忘れは使い方の誤り（%j）', (argv, mentioned) => {
    const parsed = parseGenerateTypesArguments(argv);
    expect(parsed.ok).toBe(false);
    expect(parsed.ok ? '' : parsed.message).toContain(mentioned);
  });

  it.each([
    'com.example.class',
    'com..example',
    '.com',
    'com.',
    '1com.example',
    'com.example-forms',
    'com.example;import x',
    'com.example\nclass Injected {}',
    '_',
  ])('Java のパッケージの名前にならない値（%j）は使い方の誤り', (packageName) => {
    const parsed = parseGenerateTypesArguments([
      'form.json',
      '--java',
      'A.java',
      '--package',
      packageName,
    ]);
    expect(parsed.ok).toBe(false);
    expect(parsed.ok ? '' : parsed.message).toContain('--package');
  });

  it.each(['example', 'com.example.forms', 'jp.co.example.帳票', 'a_b.$c.d1'])(
    'Java のパッケージの名前（%j）を受け付ける',
    (packageName) => {
      const parsed = parseGenerateTypesArguments([
        'form.json',
        '--java',
        'A.java',
        '--package',
        packageName,
      ]);
      expect(parsed.ok).toBe(true);
    },
  );

  it.each([
    [['form.json', '--typescript', 'out.ts'], '--typescript'],
    [['form.json', '--ts', 'out.ts', '--json'], '--json'],
  ])('知らないオプション（%j）は使い方の誤りにする', (argv, name) => {
    const parsed = parseGenerateTypesArguments(argv);
    expect(parsed.ok).toBe(false);
    expect(parsed.ok ? '' : parsed.message).toContain(name);
  });

  it('--java のない --package は、Java の型を書き出したと見誤らないよう使い方の誤りにする', () => {
    const parsed = parseGenerateTypesArguments(['form.json', '--package', 'com.example']);
    expect(parsed.ok).toBe(false);
    expect(parsed.ok ? '' : parsed.message).toContain('--java');
  });

  it('帳票定義より多いファイルは、捨てずに使い方の誤りにする', () => {
    const parsed = parseGenerateTypesArguments(['form.json', 'other.json']);
    expect(parsed.ok).toBe(false);
    expect(parsed.ok ? '' : parsed.message).toContain('other.json');
  });
});

describe('generateJavaRecord のパッケージの名前', () => {
  it('Java のパッケージの名前にならない値は、呼び出し方の誤りとして例外にする', () => {
    const definition = validateDefinition(labelDefinition);
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    expect(() =>
      generateJavaRecord(definition.value, { packageName: 'com.example;\nclass Injected {}' }),
    ).toThrow('パッケージ');
  });
});
