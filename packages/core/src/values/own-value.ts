/**
 * 辞書（印字データの値・一覧、帳票定義の inputs・texts・formats など）から、そのオブジェクト自身が持つキーの値だけを取り出す。
 *
 * 項目名などは英字で始まる名前なので、toString・constructor・valueOf も書ける。record[key] と書くと、
 * そのキーがなくても Object.prototype の関数を拾い、値があるものとして扱ってしまうため、辞書は必ずこの関数で引く。
 *
 * @param record 辞書。undefined なら undefined を返す
 * @param key 引く名前
 * @returns 自身が持つキーなら値、そうでなければ undefined
 *
 * @example ownValue({}, 'toString') // undefined
 * @example ownValue({ toString: '文字' }, 'toString') // '文字'
 */
export function ownValue<T>(
  record: Readonly<Record<string, T>> | undefined,
  key: string,
): T | undefined {
  return record !== undefined && Object.hasOwn(record, key) ? record[key] : undefined;
}
