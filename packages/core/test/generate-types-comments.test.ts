import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import ts from 'typescript';
import { afterAll, describe, expect, it } from 'vitest';
import { generateJavaRecord, generateTypeScriptTypes, type FormDefinition } from '../src/index.js';
import { copy, flowDefinition } from './fixtures.js';
import { validDefinitionOf } from './helpers.js';

/**
 * 帳票定義の自由な文（title・label・description）は、生成するコードのコメントに入る。
 * コメントを閉じる文字・改行・Java の \u の並びを含んでも、コンパイルでき、コードが紛れ込まないことを確かめる。
 */

/** コメントを壊す文。改行の後ろは、そのままだとコードとして読まれる。 */
const HOSTILE_TITLE =
  '危険な名前 C:\\users\\a */ \\u000a class InjectedTitle {}\nexport const injectedTitle = 1; class InjectedTitleLine {}';
const HOSTILE_TEXTS = [
  'ラベル */ export const injectedLabel = 1; /*',
  '改行\r\nexport const injectedCr = 1;\rclass InjectedCr {}',
  '行区切り\u2028export const injectedLs = 1;\u2029class InjectedPs {}',
  'フォルダ C:\\users\\name と \\u0022 と末尾の \\',
];

function hostileDefinition(): FormDefinition {
  const input = copy(flowDefinition) as Record<string, any>;
  input.title = HOSTILE_TITLE;
  input.inputs.values = {
    title: { type: 'string', label: HOSTILE_TEXTS[0], description: HOSTILE_TEXTS[1] },
    path: { type: 'string', label: HOSTILE_TEXTS[2], description: HOSTILE_TEXTS[3] },
  };
  input.inputs.lists.lines.label = HOSTILE_TEXTS[3];
  input.inputs.lists.lines.fields.name.description = HOSTILE_TEXTS[0];
  return validDefinitionOf(input);
}

describe('生成するコードのコメント', () => {
  const definition = hostileDefinition();

  it('TypeScript：構文の誤りがなく、interface のほかの文が紛れ込まない', () => {
    const code = generateTypeScriptTypes(definition);
    const output = ts.transpileModule(code, {
      reportDiagnostics: true,
      compilerOptions: { target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.ESNext },
    });
    expect(output.diagnostics?.map((item) => item.messageText)).toEqual([]);
    const file = ts.createSourceFile('types.ts', code, ts.ScriptTarget.ES2022, true);
    expect(file.statements.map((statement) => ts.SyntaxKind[statement.kind])).toEqual([
      'InterfaceDeclaration',
      'InterfaceDeclaration',
      'InterfaceDeclaration',
      'InterfaceDeclaration',
    ]);
  });

  it('コメントの改行・*\/・\\ を、改行のない・閉じない・\\ を重ねた形にする', () => {
    const code = generateTypeScriptTypes(definition);
    expect(code).not.toMatch(/[\r\u2028\u2029]/u);
    expect(code).toContain('C:\\\\users\\\\a *\\/ \\\\u000a class InjectedTitle {} export const');
  });

  const javac = spawnSync('javac', ['-version'], { encoding: 'utf8' });
  const hasJavac = javac.status === 0;
  const workDirectory = mkdtempSync(join(tmpdir(), 'paperloom-generate-types-'));
  afterAll(() => rmSync(workDirectory, { recursive: true, force: true }));

  /** 生成した record を javac でコンパイルし、結果と出力先を返す。 */
  function compileJava(source: string, name: string, caseName: string) {
    const sources = join(workDirectory, caseName, 'src');
    const classes = join(workDirectory, caseName, 'classes');
    writeJavaSource(sources, 'dev/paperloom/pdf/definition/FormData.java', FORM_DATA_STUB);
    writeJavaSource(sources, `example/forms/${name}.java`, source);
    const result = spawnSync(
      'javac',
      [
        '-encoding',
        'UTF-8',
        '-d',
        classes,
        join(sources, 'dev/paperloom/pdf/definition/FormData.java'),
        join(sources, `example/forms/${name}.java`),
      ],
      { encoding: 'utf8' },
    );
    return { result, classes };
  }

  it.skipIf(!hasJavac)('Java：javac でコンパイルでき、クラスが紛れ込まない', () => {
    const { result, classes } = compileJava(
      generateJavaRecord(definition, { packageName: 'example.forms' }),
      'TestFlowData',
      'comments',
    );
    expect(result.stderr).toBe('');
    expect(result.status).toBe(0);
    for (const injected of ['InjectedTitle', 'InjectedTitleLine', 'InjectedCr', 'InjectedPs']) {
      expect(existsSync(join(classes, 'example/forms', `${injected}.class`))).toBe(false);
    }
  });

  // 部品の名前が java.util.List などの型の名前と同じでも、式の中の List.of() が部品と取り違えられない
  it.skipIf(!hasJavac)('Java：java.util の型と同じ名前の一覧・項目でもコンパイルできる', () => {
    const input = copy(flowDefinition) as Record<string, any>;
    input.inputs.values = {
      title: { type: 'string' },
      List: { type: 'string' },
      Map: { type: 'string' },
      LinkedHashMap: { type: 'date' },
      LocalDate: { type: 'string' },
      LocalDateTime: { type: 'datetime' },
      LocalTime: { type: 'time' },
      java: { type: 'string' },
    };
    input.inputs.lists = {
      lines: { fields: { name: { type: 'string' }, amount: { type: 'number' } } },
      List: {
        fields: {
          Map: { type: 'string' },
          LocalDate: { type: 'date' },
          LocalDateTime: { type: 'datetime' },
          LocalTime: { type: 'time' },
        },
      },
      Map: { fields: { name: { type: 'string' } } },
      LinkedHashMap: { fields: { name: { type: 'string' } } },
      java: { fields: { name: { type: 'string' } } },
    };
    const { result } = compileJava(
      generateJavaRecord(validDefinitionOf(input), { packageName: 'example.forms' }),
      'TestFlowData',
      'names',
    );
    expect(result.stderr).toBe('');
    expect(result.status).toBe(0);
  });
});

/** 生成した record が使う Paperloom の FormData の代わり（コンパイルのためだけのもの）。 */
const FORM_DATA_STUB = [
  'package dev.paperloom.pdf.definition;',
  '',
  'import java.util.List;',
  'import java.util.Map;',
  '',
  'public record FormData(Map<String, Object> values, Map<String, List<Map<String, Object>>> lists) {}',
  '',
].join('\n');

function writeJavaSource(root: string, path: string, source: string): void {
  const file = join(root, path);
  mkdirSync(join(file, '..'), { recursive: true });
  writeFileSync(file, source);
}
