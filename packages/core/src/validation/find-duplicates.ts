/** 一覧の中で、前に同じ名前が出てきた要素と、その位置。 */
export interface Duplicate<T> {
  readonly item: T;
  readonly index: number;
}

/**
 * 一覧の中で、前に同じ名前（id・版の番号など）が出てきた要素を、出てきた順に返す。
 * 最初に出てきたものは重複に数えず、2つ目以降を知らせる（どれを直せばよいかが分かるように）。
 *
 * @param keyOf 比べる名前
 * @returns 重複した要素と、その位置。なければ空
 * @example findDuplicates(['a', 'b', 'a'], (id) => id) // [{ item: 'a', index: 2 }]
 */
export function findDuplicates<T>(
  items: readonly T[],
  keyOf: (item: T) => string | number,
): Duplicate<T>[] {
  const seen = new Set<string | number>();
  const duplicates: Duplicate<T>[] = [];
  items.forEach((item, index) => {
    const key = keyOf(item);
    if (seen.has(key)) {
      duplicates.push({ item, index });
    }
    seen.add(key);
  });
  return duplicates;
}
