import { IDENTIFIER_PATTERN } from '../definition/primitives.js';
import { isJsonObject } from '../definition/unknown-value.js';
import type { Issue } from './issue.js';

/** 場所のうち、いちばん内側の部品を指す先頭の部分（/body と /children/番号 の繰り返し）。 */
const COMPONENT_PATH = /^\/body(?:\/children\/\d+)*(?=\/|$)/;

/**
 * 検証結果や診断に、問題のある部品の id（componentId）を添える。
 * 場所（path）は並び順の番号なので、手前に部品を足すと変わる。id のある部品は、版が変わっても同じ名前で追えるようにする。
 *
 * - 表の列や when の問題は、その表・部品の id を添える
 * - 部品に id がなければ何も添えない。親の部品の id で代えると、直す部品を取り違えるため
 *
 * @param issues 検証結果か診断。場所は definition の中の JSON Pointer
 * @param definition 帳票定義。形の検証に通っていない値も渡せる
 * @returns 同じ順の検証結果。部品の id が分かるものだけに componentId が付く
 *
 * @example
 * withComponentIds([issueAt('/body/children/1/fontPt')], definition) // [{ …, componentId: 'itemName' }]
 */
export function withComponentIds(issues: readonly Issue[], definition: unknown): Issue[] {
  return issues.map((issue) => {
    const componentId = componentIdAt(definition, issue.path);
    return componentId === undefined ? issue : { ...issue, componentId };
  });
}

function componentIdAt(definition: unknown, path: string): string | undefined {
  const componentPath = COMPONENT_PATH.exec(path)?.[0];
  if (componentPath === undefined) return undefined;
  const id = propertyOf(valueAt(definition, componentPath), 'id');
  // 形の誤った id は、改行などを含むことがあり、部品を指す名前として使えない。
  return typeof id === 'string' && IDENTIFIER_PATTERN.test(id) ? id : undefined;
}

function valueAt(definition: unknown, componentPath: string): unknown {
  return componentPath
    .slice(1)
    .split('/')
    .reduce<unknown>(
      (value, segment) =>
        Array.isArray(value) ? (value as unknown[])[Number(segment)] : propertyOf(value, segment),
      definition,
    );
}

function propertyOf(value: unknown, name: string): unknown {
  return isJsonObject(value) && Object.hasOwn(value, name) ? value[name] : undefined;
}
