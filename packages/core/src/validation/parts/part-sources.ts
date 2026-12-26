import type { Issue } from '../issue.js';

/** 帳票に組み込んだ共通部品1つ。どの場所が、どのファイルから来たかをたどるために使う。 */
export interface ResolvedPart {
  /** 使う場所の id。共通部品の中で使った共通部品では、外側の名前が前に付く（例：header_address）。 */
  readonly id: string;
  /** 共通部品の id・版・名前。 */
  readonly partId: string;
  readonly version: number;
  readonly title: string;
  /** 共通部品のファイル。検証した帳票定義のファイルからの相対パス。 */
  readonly file: string;
  /** 組み込んだ場所。展開した後の帳票定義での JSON Pointer。 */
  readonly path: string;
  /** 共通部品の中で使ったときの、外側の使う場所の id。 */
  readonly parentId?: string;
}

/** 使う場所に書く項目。この項目の問題は、共通部品のファイルではなく使う側を直す。 */
export const KEYS_OF_USE: readonly string[] = [
  'id',
  'description',
  'when',
  'xMm',
  'yMm',
  'widthMm',
  'heightMm',
  'weight',
];

/**
 * 共通部品の中の問題に、直すファイルとその中の場所（source）を添える。場所（path）は展開した後の帳票定義の中を指すので、
 * そのままでは、帳票定義のファイルを開いても該当する行がない。
 *
 * @param parts resolveDefinition が返した、組み込んだ共通部品
 * @example
 * withPartSources([issueAt('/body/children/0/children/1/fontPt')], parts)
 * // [{ …, source: { file: 'parts/address-v1.json', path: '/body/children/1/fontPt' } }]
 */
export function withPartSources(issues: readonly Issue[], parts: readonly ResolvedPart[]): Issue[] {
  return issues.map((issue) => {
    if (issue.source !== undefined) return issue;
    const part = deepestOf(parts.filter(({ path }) => isInsidePart(issue.path, path)));
    if (part === undefined) return issue;
    const path = `/body${issue.path.slice(part.path.length)}`;
    return { ...issue, source: { file: part.file, path } };
  });
}

/**
 * 部品を持ち込んだ共通部品。共通部品の中の部品か、共通部品のいちばん外側の部品でなければ undefined。
 *
 * @param path 部品の場所（展開した後の帳票定義での JSON Pointer）
 * @param parts resolveDefinition が返した、組み込んだ共通部品
 * @example findPartAt('/body/children/0/children/1', parts)?.partId // 'address'
 */
export function findPartAt(path: string, parts: readonly ResolvedPart[]): ResolvedPart | undefined {
  return deepestOf(parts.filter((part) => `${path}/`.startsWith(`${part.path}/`)));
}

/** 共通部品の中の共通部品を先に選ぶ。 */
function deepestOf(parts: readonly ResolvedPart[]): ResolvedPart | undefined {
  return parts.reduce<ResolvedPart | undefined>(
    (deepest, part) =>
      deepest === undefined || part.path.length > deepest.path.length ? part : deepest,
    undefined,
  );
}

function isInsidePart(path: string, partPath: string): boolean {
  if (!path.startsWith(`${partPath}/`)) return false;
  const [firstKey = ''] = path.slice(partPath.length + 1).split('/');
  return !KEYS_OF_USE.includes(firstKey);
}
