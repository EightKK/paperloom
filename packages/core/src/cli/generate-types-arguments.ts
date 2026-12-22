import { isJavaPackageName } from '../tools/java-names.js';
import { splitArguments, type CommandSpec, type ParsedArguments } from './command-line.js';

/** generate-types コマンドの引数。 */
export interface GenerateTypesArguments {
  readonly definitionFile: string;
  /** TypeScript の型を書き出すファイル。--ts・--java のどちらもなければ、標準出力に書く。 */
  readonly tsFile: string | undefined;
  /** Java の record を書き出すファイル。 */
  readonly javaFile: string | undefined;
  /** Java の record のパッケージ。--java には必須。 */
  readonly packageName: string | undefined;
}

/** 受け付ける引数。ファイルは帳票定義の1つだけ。 */
const SPEC: CommandSpec = {
  valueOptions: new Set(['--ts', '--java', '--package']),
  flagOptions: new Set(),
  maxFiles: 1,
};

/**
 * 引数を解釈する。--ts・--java・--package の次の値はオプションの値、それ以外の -- で始まらない値は帳票定義の
 * ファイルとして扱う。
 *
 * @returns 帳票定義がない、オプションの値がない、知らないオプションがある、ファイルが多すぎる、--java に
 *   --package がない、--package に --java がない、--package が Java のパッケージの名前でないときは ok: false と理由（使い方の誤り）
 * @example parseGenerateTypesArguments(['form.json', '--ts', 'form-data.ts']) // { ok: true, value: { definitionFile: 'form.json', tsFile: 'form-data.ts', … } }
 */
export function parseGenerateTypesArguments(
  argv: readonly string[],
): ParsedArguments<GenerateTypesArguments> {
  const parsed = splitArguments(argv, SPEC);
  if (!parsed.ok) {
    return parsed;
  }
  const { files, values } = parsed.value;
  const [definitionFile] = files;
  if (definitionFile === undefined) {
    return { ok: false, message: '帳票定義のファイルを指定してください' };
  }
  const javaFile = values.get('--java');
  const packageName = values.get('--package');
  if (javaFile !== undefined && packageName === undefined) {
    return {
      ok: false,
      message: '--java には、record のパッケージ（--package）も指定してください',
    };
  }
  if (javaFile === undefined && packageName !== undefined) {
    // 黙って無視すると TypeScript の型だけを出力し、Java の record を書き出したと見誤る。
    return {
      ok: false,
      message:
        '--package は Java の record のパッケージです。書き出すファイル（--java）も指定してください',
    };
  }
  if (packageName !== undefined && !isJavaPackageName(packageName)) {
    return {
      ok: false,
      message: `--package ${JSON.stringify(packageName)} は Java のパッケージの名前になりません。com.example.forms のように、予約語でない名前を . でつないで書いてください`,
    };
  }
  return {
    ok: true,
    value: { definitionFile, tsFile: values.get('--ts'), javaFile, packageName },
  };
}
