// print-check が描く組と、期待するページ数を合わせる。
//
// 組は帳票の一覧（catalog.json）から作り（listCompareCases）、print-check は期待するページ数だけを持つ。
// 組を手で書き写すと、帳票や試し刷りのデータを足したときに書き漏れ、確かめないまま成功と出るため。

/**
 * 帳票の一覧の組に、期待するページ数を付ける。期待するページ数のない組（書き漏れ）と、一覧にない組の期待
 * （帳票やデータを消したあとの書き残し）も返し、print-check はどちらも失敗にする。
 *
 * @param {readonly { name: string, query: string }[]} catalogCases 帳票の一覧の組（listCompareCases の結果）
 * @param {Readonly<Record<string, number>>} expectedPages 組の名前（<帳票の id>-v<版>-<データの id>）ごとの期待するページ数
 * @returns {{ cases: { name: string, query: string, pages: number }[], missing: string[], unknown: string[] }}
 *   描く組、期待するページ数のない組の名前、一覧にない組の名前
 * @example printCheckCases([{ name: 'itemLabel-v1-batch', query: 'form=itemLabel&version=1&dataset=batch' }], { 'itemLabel-v1-batch': 3 })
 */
export function printCheckCases(catalogCases, expectedPages) {
  const cases = [];
  const missing = [];
  for (const { name, query } of catalogCases) {
    const pages = Object.hasOwn(expectedPages, name) ? expectedPages[name] : undefined;
    if (pages === undefined) missing.push(name);
    else cases.push({ name, query, pages });
  }
  const names = new Set(catalogCases.map((testCase) => testCase.name));
  const unknown = Object.keys(expectedPages).filter((name) => !names.has(name));
  return { cases, missing, unknown };
}
