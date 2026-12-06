import { splitArguments, type ParsedArguments } from './command-line.js';

/** sample-data コマンドの引数。 */
export interface SampleDataArguments {
  readonly definitionFile: string;
  /** 基の印字データ。バーコード・画像に使う項目は、この値を使う。 */
  readonly baseFile: string | undefined;
  /** 書き出すファイル。省くと標準出力に書く。 */
  readonly outFile: string | undefined;
}

const VALUE_OPTIONS: ReadonlySet<string> = new Set(['--out']);

/**
 * 引数を解釈する。--out の次の値は出力のファイル、それ以外の -- で始まらない値は、帳票定義・基の印字データの
 * 順のファイルとして扱う。
 *
 * @returns 帳票定義がない、--out の値がないときは ok: false と理由（使い方の誤り）
 *
 * @example parseSampleDataArguments(['form.json', '--out', 'worst.json']) // { ok: true, value: { definitionFile: 'form.json', baseFile: undefined, outFile: 'worst.json' } }
 */
export function parseSampleDataArguments(
  argv: readonly string[],
): ParsedArguments<SampleDataArguments> {
  const parsed = splitArguments(argv, VALUE_OPTIONS);
  if (!parsed.ok) {
    return parsed;
  }
  const [definitionFile, baseFile] = parsed.value.files;
  if (definitionFile === undefined) {
    return { ok: false, message: '帳票定義のファイルを指定してください' };
  }
  return {
    ok: true,
    value: { definitionFile, baseFile, outFile: parsed.value.values.get('--out') },
  };
}
