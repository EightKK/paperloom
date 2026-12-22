import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import ts from 'typescript';
import { afterAll, describe, expect, it } from 'vitest';
import {
  generateJavaRecord,
  generateTypeScriptTypes,
  validateRecords,
  type FormDefinition,
} from '../src/index.js';
import { copy, flowDefinition } from './fixtures.js';
import { validDefinitionOf } from './helpers.js';

/**
 * 帳票定義の自由な文（title・label・description）は、生成するコードのコメントに入る。
 * コメントを閉じる文字・改行・Java の \u の並びを含んでも、コンパイルでき、コードが紛れ込まないことを確かめる。
 */

/**
 * javac・java を動かす環境変数。JAVA_TOOL_OPTIONS などがあると JVM が標準エラーに「Picked up …」と書き、
 * 警告が出ていないことを確かめられないので外す。
 */
const JAVA_ENVIRONMENT = Object.fromEntries(
  Object.entries(process.env).filter(
    ([name]) => !['JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS'].includes(name),
  ),
);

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

  const javac = spawnSync('javac', ['-version'], { encoding: 'utf8', env: JAVA_ENVIRONMENT });
  const hasJavac = javac.status === 0;
  const workDirectory = mkdtempSync(join(tmpdir(), 'paperloom-generate-types-'));
  afterAll(() => rmSync(workDirectory, { recursive: true, force: true }));

  /**
   * 生成した record を javac でコンパイルし、結果と出力先を返す。extra は、同じ example.forms に置く
   * ほかのクラス（名前とソース）。
   */
  function compileJava(
    source: string,
    name: string,
    caseName: string,
    extra: Readonly<Record<string, string>> = {},
  ) {
    const sources = join(workDirectory, caseName, 'src');
    const classes = join(workDirectory, caseName, 'classes');
    const files = { [name]: source, ...extra };
    writeJavaSource(sources, 'dev/paperloom/pdf/definition/FormData.java', FORM_DATA_STUB);
    for (const [className, text] of Object.entries(files)) {
      writeJavaSource(sources, `example/forms/${className}.java`, text);
    }
    const result = spawnSync(
      'javac',
      [
        '-encoding',
        'UTF-8',
        '-d',
        classes,
        join(sources, 'dev/paperloom/pdf/definition/FormData.java'),
        ...Object.keys(files).map((className) => join(sources, `example/forms/${className}.java`)),
      ],
      { encoding: 'utf8', env: JAVA_ENVIRONMENT },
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

  it.skipIf(!hasJavac)('Java：record と同じ名前の一覧があってもコンパイルできる', () => {
    // 帳票の id が order、一覧が OrderData。record の名前（OrderData）が、一覧の部品の名前と重なる。
    const input = copy(flowDefinition) as Record<string, any>;
    input.id = 'order';
    input.inputs.lists = { OrderData: { fields: { name: { type: 'string' } } } };
    input.body.children = [];
    const source = generateJavaRecord(validDefinitionOf(input), { packageName: 'example.forms' });
    const { result } = compileJava(source, 'OrderData', 'same-name');
    expect(result.stderr).toBe('');
    expect(result.status).toBe(0);
  });

  // LocalDateTime・LocalTime は秒より細かい部分を切り捨てて渡す。秒が 0 なら秒を書かない形（HH:mm）になるが、
  // それも印字データとして受け付ける形であることを、実際に動かして確かめる。
  it.skipIf(!hasJavac)(
    'Java：日時・時刻は、印字データとして受け付ける秒までの文字列にして渡す',
    () => {
      const input = copy(flowDefinition) as Record<string, any>;
      input.inputs.values = {
        title: { type: 'string' },
        printedAt: { type: 'datetime' },
        startsAt: { type: 'time' },
        endsAt: { type: 'time' },
      };
      const definition = validDefinitionOf(input);
      const main = [
        'package example.forms;',
        '',
        'public class Main {',
        '  public static void main(String[] args) {',
        '    var values = new TestFlowData.Values(',
        '        null,',
        '        java.time.LocalDateTime.of(2026, 12, 4, 13, 7, 5, 999_999_999),',
        '        java.time.LocalTime.of(9, 5),',
        '        java.time.LocalTime.of(23, 59, 59, 1));',
        '    System.out.print(new TestFlowData(values, java.util.List.of()).toFormData().values());',
        '  }',
        '}',
        '',
      ].join('\n');
      const { result, classes } = compileJava(
        generateJavaRecord(definition, { packageName: 'example.forms' }),
        'TestFlowData',
        'times',
        { Main: main },
      );
      expect(result.stderr).toBe('');
      const run = spawnSync('java', ['-cp', classes, 'example.forms.Main'], {
        encoding: 'utf8',
        env: JAVA_ENVIRONMENT,
      });
      expect(run.stdout).toBe('{printedAt=2026-12-04T13:07:05, startsAt=09:05, endsAt=23:59:59}');
      const values = { printedAt: '2026-12-04T13:07:05', startsAt: '09:05', endsAt: '23:59:59' };
      expect(validateRecords(definition, { values, lists: { lines: [] } }).ok).toBe(true);
    },
  );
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
