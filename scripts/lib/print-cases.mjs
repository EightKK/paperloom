// print-check が描く組と、期待するページ数を合わせる。
//
// 組は帳票の一覧（catalog.json）から作り（listCompareCases）、print-check は期待するページ数だけを持つ。
// 組を手で書き写すと、帳票や試し刷りのデータを足したときに書き漏れ、確かめないまま成功と出るため。
// 帳票の一覧のほかに、Java のテストと同じ帳票定義と印字データで確かめる組（test/rendering/print-pages）も描く。
import { mountedFileUrl } from '../../packages/cli/src/lib/static-server.mjs';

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

/**
 * ブラウザと Java の両方で確かめる組（test/rendering/print-pages/cases.json）を、print-check が描く組にする。
 * 帳票定義と印字データは、サンプルアプリの配信でフォルダを割り当てた URL（prefix）から、直接開かせる。
 *
 * @param {{ cases: readonly { name: string, definition: string, data: string, pages: number }[] }} printPages 読み込んだ cases.json
 * @param {string} prefix test/rendering/print-pages を割り当てた URL の先頭部分（例：/print-pages/）
 * @returns {{ name: string, query: string, pages: number }[]} 描く組と、期待するページ数
 * @example printPagesCases({ cases: [{ name: 'a', definition: 'a.json', data: 'a-data.json', pages: 3 }] }, '/print-pages/')
 */
export function printPagesCases(printPages, prefix) {
  return printPages.cases.map(({ name, definition, data, pages }) => ({
    name,
    query: new URLSearchParams({
      definition: mountedFileUrl(prefix, definition),
      data: mountedFileUrl(prefix, data),
    }).toString(),
    pages,
  }));
}
