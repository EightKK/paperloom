/**
 * コマンドの引数の解釈で共通に使う部品。誤りは例外にせず、使い方の誤り（終了コード 2）として知らせる
 * 理由を返す。
 *
 * 知らないオプションと多すぎるファイルも誤りにする。書き間違えたオプション（--lnit など）や余分なファイルを
 * 黙って無視すると、点検したつもりで点検を飛ばし、成功と見誤るため（確認用のスクリプトの scripts/lib/arguments.mjs
 * と同じ考え方）。
 */

/** 引数の解釈の結果。ok: false なら、message を使い方と一緒に知らせて終了コード 2 で終わる。 */
export type ParsedArguments<T> =
  { readonly ok: true; readonly value: T } | { readonly ok: false; readonly message: string };

/** 引数を、ファイル・値を取るオプション・値を取らないオプションに分けたもの。 */
export interface CommandLine {
  /** -- で始まらない引数（ファイル）。書いた順。 */
  readonly files: readonly string[];
  /** 値を取るオプションの値。同じオプションを2回書いたときは後のもの。 */
  readonly values: ReadonlyMap<string, string>;
  /** 値を取らないオプション（--json など）。 */
  readonly flags: ReadonlySet<string>;
}

/** コマンドが受け付ける引数。 */
export interface CommandSpec {
  /** 値を取るオプション（--out など）。次の引数を値として読む。 */
  readonly valueOptions: ReadonlySet<string>;
  /** 値を取らないオプション（--json など）。 */
  readonly flagOptions: ReadonlySet<string>;
  /** -- で始まらない引数（ファイル）の数の上限。 */
  readonly maxFiles: number;
}

/**
 * 引数を分ける。値を取るオプションの次の引数がない、または -- で始まるときは、値の書き忘れとして誤りにする
 * （--catalog --json の --json を、カタログのファイルと取り違えない）。知らないオプションと、上限より多い
 * ファイルも誤りにする。
 *
 * @example splitArguments(['a.json', '--out', 'b.json'], { valueOptions: new Set(['--out']), flagOptions: new Set(), maxFiles: 1 }) // files: ['a.json']
 */
export function splitArguments(
  argv: readonly string[],
  spec: CommandSpec,
): ParsedArguments<CommandLine> {
  const files: string[] = [];
  const values = new Map<string, string>();
  const flags = new Set<string>();
  for (let index = 0; index < argv.length; index += 1) {
    const arg = argv[index] ?? '';
    if (spec.valueOptions.has(arg)) {
      const value = argv[index + 1];
      if (value === undefined || value.startsWith('--')) {
        return { ok: false, message: `${arg} の値がありません。${arg} の後に値を書いてください` };
      }
      values.set(arg, value);
      index += 1;
    } else if (spec.flagOptions.has(arg)) {
      flags.add(arg);
    } else if (arg.startsWith('--')) {
      return { ok: false, message: `知らないオプションです：${arg}` };
    } else {
      files.push(arg);
    }
  }
  if (files.length > spec.maxFiles) {
    return { ok: false, message: `引数が多すぎます：${files.slice(spec.maxFiles).join(' ')}` };
  }
  return { ok: true, value: { files, values, flags } };
}

/**
 * 正の有限の数のオプション（--dpi・--min-font-pt）。書いていなければ undefined。数でない・0 以下・無限大は
 * 誤りにする（NaN のまま点検に渡すと、どの比較も偽になり、点検が黙って行われなくなる）。
 */
export function positiveNumberOf(
  line: CommandLine,
  name: string,
): ParsedArguments<number | undefined> {
  const text = line.values.get(name);
  if (text === undefined) {
    return { ok: true, value: undefined };
  }
  const value = text.trim() === '' ? Number.NaN : Number(text);
  return Number.isFinite(value) && value > 0
    ? { ok: true, value }
    : { ok: false, message: `${name} には正の数を書いてください（${JSON.stringify(text)}）` };
}
