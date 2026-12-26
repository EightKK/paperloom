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
