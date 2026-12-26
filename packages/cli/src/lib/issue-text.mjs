// 検証と描画の問題を、結果に書く1行の文にする。

/**
 * 問題を1行にする。共通部品の中の問題には、直すファイルとその中の場所も書く。
 *
 * @param {{ code: string, path: string, message: string, source?: { file: string, path: string } | undefined }} issue 問題
 * @returns {string}
 * @example issueText({ code: 'schema.invalid', path: '/body', message: '値がありません' }) // 'schema.invalid /body 値がありません'
 */
export function issueText({ code, path, message, source }) {
  const from = source === undefined ? '' : `［共通部品 ${source.file} の ${source.path}］`;
  return `${code} ${path}${from} ${message}`;
}

/** 部品の代わりに、描けなかったことを示す枠を描いた問題。 */
const UNDRAWN_CODES = ['render.asset_missing', 'render.barcode_invalid'];

/**
 * 部品を描けなかった問題（画像がない・バーコードにできない）か。書体にない文字のように、部品は描けている問題は含めない。
 *
 * @param {string} text issueText の形の文
 * @returns {boolean}
 * @example isUndrawn('render.asset_missing /body/children/0 画像を読み込めません') // true
 */
export function isUndrawn(text) {
  return UNDRAWN_CODES.some((code) => text.startsWith(`${code} `));
}

/** RenderCommand が標準エラーに出す、検証と描画の問題のうち、エラーのもの。 */
const JAVA_ERROR = /^エラー ([a-z]+\.[a-z_]+ .*)$/;

/**
 * 画面の検証と描画の問題のうち、エラーを1行ずつの文にする。警告（文字のはみ出しなど）は含めない。
 *
 * @param {readonly import('./chrome.mjs').ScreenIssue[]} issues 画面の問題
 * @returns {string[]}
 * @example browserErrorsOf(issues) // ['render.asset_missing /body/children/0 画像「images/a.png」を読み込めません']
 */
export function browserErrorsOf(issues) {
  return issues.filter(({ severity }) => severity === 'error').map(issueText);
}

/**
 * Java の標準エラーから、検証と描画のエラーを取り出す。警告（文字のはみ出しなど）は含めない。
 *
 * @param {string} stderr RenderCommand の標準エラー
 * @returns {string[]}
 * @example javaErrorsOf(result.stderr)
 */
export function javaErrorsOf(stderr) {
  return stderr.split(/\r?\n/).flatMap((line) => JAVA_ERROR.exec(line)?.[1] ?? []);
}
