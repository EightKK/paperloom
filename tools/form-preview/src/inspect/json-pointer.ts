/**
 * JSON Pointer（/body/children/0 など）の指す値を返す。ない場所なら undefined。
 * 描画した要素の data-pl-path と検証結果の path は、どちらもこの形で帳票定義の場所を指す。
 */
export function valueAtPointer(root: unknown, pointer: string): unknown {
  if (pointer === '') {
    return root;
  }
  if (!pointer.startsWith('/')) {
    return undefined;
  }
  let current: unknown = root;
  for (const token of pointer.slice(1).split('/')) {
    const key = token.replaceAll('~1', '/').replaceAll('~0', '~');
    if (typeof current !== 'object' || current === null || !Object.hasOwn(current, key)) {
      return undefined;
    }
    current = (current as Readonly<Record<string, unknown>>)[key];
  }
  return current;
}
