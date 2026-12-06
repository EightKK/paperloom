import type { LintOptions } from '../tools/lint-definition.js';
import { positiveNumberOf, splitArguments, type ParsedArguments } from './command-line.js';

/** validate コマンドの引数。 */
export interface ValidateArguments {
  readonly catalogFile: string | undefined;
  readonly files: readonly string[];
  readonly asJson: boolean;
  readonly isQuiet: boolean;
  /** --lint を付けたときの点検の設定。付けなければ undefined（点検しない）。 */
  readonly lint: LintOptions | undefined;
}

/** 値を取るオプション。次の引数を値として読み、ファイルの名前に数えない。 */
const VALUE_OPTIONS: ReadonlySet<string> = new Set(['--catalog', '--dpi', '--min-font-pt']);

/**
 * validate コマンドの引数を解釈する。--catalog の次の値はカタログのファイル、--dpi・--min-font-pt の
 * 次の値は点検の設定、それ以外の -- で始まらない値は帳票定義と印字データのファイルとして扱う。
 *
 * @returns 値を取るオプションの値がない、--dpi・--min-font-pt が正の数でないときは ok: false と理由
 * @example parseValidateArguments(['form.json', '--lint', '--dpi', '203']) // { ok: true, value: { files: ['form.json'], … } }
 */
export function parseValidateArguments(
  argv: readonly string[],
): ParsedArguments<ValidateArguments> {
  const parsed = splitArguments(argv, VALUE_OPTIONS);
  if (!parsed.ok) {
    return parsed;
  }
  const line = parsed.value;
  const dpi = positiveNumberOf(line, '--dpi');
  if (!dpi.ok) {
    return dpi;
  }
  const minFontPt = positiveNumberOf(line, '--min-font-pt');
  if (!minFontPt.ok) {
    return minFontPt;
  }
  const lint: LintOptions | undefined = line.flags.has('--lint')
    ? { dpi: dpi.value, minFontPt: minFontPt.value, isMonochrome: line.flags.has('--monochrome') }
    : undefined;
  return {
    ok: true,
    value: {
      catalogFile: line.values.get('--catalog'),
      files: line.files,
      asJson: line.flags.has('--json'),
      isQuiet: line.flags.has('--quiet'),
      lint,
    },
  };
}
