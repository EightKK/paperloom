import { splitArguments, type CommandSpec, type ParsedArguments } from './command-line.js';

/** sample-data コマンドの引数。 */
export interface SampleDataArguments {
  readonly definitionFile: string;
  /** 基の印字データ。バーコード・画像に使う項目は、この値を使う。 */
  readonly baseFile: string | undefined;
  /** 書き出すファイル。省くと標準出力に書く。 */
  readonly outFile: string | undefined;
  /** 規則ごとの試験データ（正常系と異常系）を書き出すフォルダ。省くと、いちばん厳しいデータを1件だけ作る。 */
  readonly casesDirectory: string | undefined;
  /** 規則ごとの試験データの文字の並びを決める番号。 */
  readonly seed: number | undefined;
}

/** 受け付ける引数。ファイルは帳票定義と基の印字データの2つまで。 */
const SPEC: CommandSpec = {
  valueOptions: new Set(['--out', '--cases', '--seed']),
  flagOptions: new Set(),
  maxFiles: 2,
};

/**
 * 引数を解釈する。--out の次の値は出力のファイル、それ以外の -- で始まらない値は、帳票定義・基の印字データの
 * 順のファイルとして扱う。
 *
 * @returns 帳票定義がない、--out の値がない、知らないオプションがある、ファイルが多すぎるときは ok: false と
 *   理由（使い方の誤り）
 *
 * @example parseSampleDataArguments(['form.json', '--out', 'worst.json']) // { ok: true, value: { definitionFile: 'form.json', baseFile: undefined, outFile: 'worst.json', … } }
 */
export function parseSampleDataArguments(
  argv: readonly string[],
): ParsedArguments<SampleDataArguments> {
  const parsed = splitArguments(argv, SPEC);
  if (!parsed.ok) {
    return parsed;
  }
  const [definitionFile, baseFile] = parsed.value.files;
  if (definitionFile === undefined) {
    return { ok: false, message: '帳票定義のファイルを指定してください' };
  }
  const { values } = parsed.value;
  const [outFile, casesDirectory, seedText] = ['--out', '--cases', '--seed'].map((name) =>
    values.get(name),
  );
  if (outFile !== undefined && casesDirectory !== undefined) {
    return { ok: false, message: '--out と --cases は同時に指定できません' };
  }
  if (seedText !== undefined && casesDirectory === undefined) {
    return { ok: false, message: '--seed は --cases と一緒に指定してください' };
  }
  const seed = seedText === undefined ? undefined : Number(seedText);
  if (seedText !== undefined && !(/^\d+$/.test(seedText) && Number.isSafeInteger(seed))) {
    return { ok: false, message: `--seed には 0 以上の整数を指定してください（${seedText}）` };
  }
  return { ok: true, value: { definitionFile, baseFile, outFile, casesDirectory, seed } };
}
