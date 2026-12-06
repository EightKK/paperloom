import type { LintOptions } from '../tools/lint-definition.js';
import {
  positiveNumberOf,
  splitArguments,
  type CommandSpec,
  type ParsedArguments,
} from './command-line.js';

/** validate コマンドの引数。 */
export interface ValidateArguments {
  readonly catalogFile: string | undefined;
  readonly files: readonly string[];
  readonly asJson: boolean;
  readonly isQuiet: boolean;
  /** --lint を付けたときの点検の設定。付けなければ undefined（点検しない）。 */
  readonly lint: LintOptions | undefined;
}

/** 受け付ける引数。ファイルは帳票定義と印字データの2つまで。 */
const SPEC: CommandSpec = {
  valueOptions: new Set(['--catalog', '--dpi', '--min-font-pt']),
  flagOptions: new Set(['--json', '--quiet', '--lint', '--monochrome']),
  maxFiles: 2,
};

/**
 * validate コマンドの引数を解釈する。--catalog の次の値はカタログのファイル、--dpi・--min-font-pt の
 * 次の値は点検の設定、それ以外の -- で始まらない値は帳票定義と印字データのファイルとして扱う。
 *
 * @returns 値を取るオプションの値がない、知らないオプションがある、ファイルが多すぎる、--catalog とファイルを
 *   同時に書いた、--dpi・--min-font-pt が正の数でないときは ok: false と理由
 * @example parseValidateArguments(['form.json', '--lint', '--dpi', '203']) // { ok: true, value: { files: ['form.json'], … } }
 */
export function parseValidateArguments(
  argv: readonly string[],
): ParsedArguments<ValidateArguments> {
  const parsed = splitArguments(argv, SPEC);
  if (!parsed.ok) {
    return parsed;
  }
  const line = parsed.value;
  // カタログを検証するときはファイルを読まないので、一緒に書いたファイルを黙って捨てない。
  if (line.values.has('--catalog') && line.files.length > 0) {
    return {
      ok: false,
      message: `--catalog と帳票定義のファイルは同時に指定できません：${line.files.join(' ')}`,
    };
  }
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
