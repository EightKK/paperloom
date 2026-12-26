import type { FormDefinition } from '../../definition/form-definition.js';
import type { PartComponent } from '../../definition/components.js';
import type { FormPart } from '../../definition/form-part.js';
import { BODY_PATH } from '../../definition/walk-components.js';
import { ownValue } from '../../values/own-value.js';
import { createError, type Issue, type IssueCode } from '../issue.js';
import { checkPassedFields, type UseProblem } from './check-passed-fields.js';
import { createPartLoader, type PartLoader } from './load-part.js';
import { KEYS_OF_USE, type ResolvedPart } from './part-sources.js';
import { componentOf, partUseOf, treeOf, type TreeNode } from './part-tree.js';
import { namespaced, renameNames } from './rename-names.js';

/**
 * 1つの帳票に組み込める共通部品の数。共通部品が共通部品を2つずつ使うと、段が増えるごとに数が倍になり、
 * 小さなファイルの組み合わせで展開が終わらなくなるので、上限で止める。
 */
export const MAX_PARTS = 200;

/** 使う場所の問題。どの場所かは、必ず id で分かる。 */
type PartIssue = Issue & { readonly componentId: string };

/** 名前の付いた書式と文言。 */
interface Names {
  readonly formats: Record<string, unknown>;
  readonly texts: Record<string, string>;
}

/** 展開しながら集めるもの。帳票と共通部品のファイルごとに1つ作る。 */
interface Collected extends Names {
  readonly parts: ResolvedPart[];
  readonly issues: PartIssue[];
}

/** いま展開しているファイル。 */
interface OpenFile {
  /** 共通部品のファイル。帳票定義では undefined。 */
  readonly file: string | undefined;
  /** このファイルの相対パスの起点になるフォルダ（帳票定義のファイルから。直下は空文字）。 */
  readonly directory: string;
  /** このファイルの body の、展開した後の場所。 */
  readonly rootPath: string;
  /** 外側から順の、展開の途中の共通部品のファイル。 */
  readonly chain: readonly string[];
  /** このファイルで参照できる項目の種類と文言。 */
  readonly fieldTypes: Readonly<Record<string, { readonly type: string }>>;
  readonly texts: Readonly<Record<string, string>>;
  readonly collected: Collected;
}

interface Expansion {
  readonly load: PartLoader;
  count: number;
}

export type ExpandResult =
  | {
      readonly ok: true;
      readonly value: FormDefinition;
      readonly parts: readonly ResolvedPart[];
    }
  | { readonly ok: false; readonly issues: readonly Issue[] };

/**
 * 帳票定義の中の共通部品を使う場所（part）を、共通部品の中身に置き換える。1つでも置き換えられなければ、問題だけを返す。
 *
 * @param definition 形の検証を通った帳票定義
 * @param directory 帳票定義のファイルのフォルダ（loadJson に渡すパスの前に付ける。直下なら空文字）
 * @param loadJson 相対パスから JSON を読み込む関数
 */
export async function expandParts(
  definition: FormDefinition,
  directory: string,
  loadJson: (reference: string) => Promise<unknown>,
): Promise<ExpandResult> {
  const { formats, texts, inputs } = definition;
  const collected = collectedOf({ formats: { ...formats }, texts: { ...texts } });
  const form: OpenFile = {
    file: undefined,
    directory,
    rootPath: BODY_PATH,
    chain: [],
    fieldTypes: inputs.values ?? {},
    texts: texts ?? {},
    collected,
  };
  const expansion: Expansion = { load: createPartLoader(loadJson), count: 0 };
  const body = await expandNode(treeOf(definition.body), BODY_PATH, form, expansion);
  if (collected.issues.length > 0) {
    return { ok: false, issues: collected.issues };
  }
  // 名前の付いた書式は、帳票定義と共通部品のどちらも形の検証を通っている。
  const names = { formats: collected.formats, texts: collected.texts } as Pick<
    FormDefinition,
    'formats' | 'texts'
  >;
  return {
    ok: true,
    value: { ...definition, ...names, body: componentOf(body) },
    parts: collected.parts,
  };
}

function collectedOf(names: Names): Collected {
  return { ...names, parts: [], issues: [] };
}

async function expandNode(
  node: TreeNode,
  path: string,
  open: OpenFile,
  expansion: Expansion,
): Promise<TreeNode> {
  const use = partUseOf(node);
  if (use !== undefined) {
    return (await expandUse(use, path, open, expansion)) ?? node;
  }
  if (node.children === undefined) return node;
  const children: TreeNode[] = [];
  // 問題の順と、数の上限に達する場所が変わらないよう、並べて読み込まずに上から順に展開する。
  for (const [index, child] of node.children.entries()) {
    children.push(await expandNode(child, `${path}/children/${index}`, open, expansion));
  }
  return { ...node, children };
}

/** 使う場所を共通部品の中身にする。できなければ問題を残して undefined を返す。 */
async function expandUse(
  use: PartComponent,
  path: string,
  open: OpenFile,
  expansion: Expansion,
): Promise<TreeNode | undefined> {
  const file = joinReference(open.directory, use.file);
  const loaded = await loadUsed(use, file, open, expansion);
  if (!loaded.ok) {
    open.collected.issues.push(
      ...loaded.problems.map(({ code, key, message }) =>
        issueIn(open, use.id, code, `${path}/${key}`, message),
      ),
    );
    return undefined;
  }
  const { id: partId, version, title, fields = {}, formats, texts, body } = loaded.part;
  const inner: OpenFile = {
    file,
    directory: directoryOf(file),
    rootPath: path,
    chain: [...open.chain, file],
    fieldTypes: fields,
    texts: texts ?? {},
    collected: collectedOf({ formats: { ...formats }, texts: { ...texts } }),
  };
  const expanded = await expandNode(treeOf(body), path, inner, expansion);
  addInner(open, path, { id: use.id, partId, version, title, file, path }, inner.collected);
  return placed(renameNames(expanded, { namespace: use.id, fields: use.fields ?? {} }), use);
}

type LoadedUse =
  | { readonly ok: true; readonly part: FormPart }
  | { readonly ok: false; readonly problems: readonly UseProblem[] };

/** 使う場所の共通部品を読み込み、組み込めることを確かめる。 */
async function loadUsed(
  use: PartComponent,
  file: string,
  open: OpenFile,
  expansion: Expansion,
): Promise<LoadedUse> {
  const fail = (code: IssueCode, key: string, message: string): LoadedUse => ({
    ok: false,
    problems: [{ code, key, message }],
  });
  expansion.count += 1;
  if (expansion.count > MAX_PARTS) {
    // 上限を超えた後の場所を1つずつ知らせると、同じ問題が並ぶので最初だけにする。
    return expansion.count === MAX_PARTS + 1
      ? fail('part.too_many', 'file', `共通部品が多すぎます（1つの帳票に ${MAX_PARTS} 個まで）`)
      : { ok: false, problems: [] };
  }
  if (open.chain.includes(file)) {
    const cycle = [...open.chain.slice(open.chain.indexOf(file)), file].join(' → ');
    return fail('part.cycle', 'file', `共通部品が循環しています：${cycle}`);
  }
  const loaded = await expansion.load(file);
  if (!loaded.ok) return fail(loaded.code, 'file', loaded.message);
  const { part } = loaded;
  if (part.version !== use.version) {
    const message = `共通部品「${file}」の版は ${part.version} で、指定した版 ${use.version} と違います`;
    return fail('part.version_mismatch', 'version', message);
  }
  const problems = checkPassedFields(use, part, open);
  return problems.length > 0 ? { ok: false, problems } : { ok: true, part };
}

/** 共通部品の中で集めた書式・文言・共通部品・問題を、使う側の名前にして加える。 */
function addInner(open: OpenFile, path: string, own: ResolvedPart, inner: Collected): void {
  const { collected } = open;
  const rename = (name: string): string => namespaced(own.id, name);
  const addNames = (kind: keyof Names, label: string): void => {
    const target: Record<string, unknown> = collected[kind];
    for (const [innerName, value] of Object.entries(inner[kind])) {
      const name = rename(innerName);
      if (ownValue(target, name) === undefined) {
        target[name] = value;
        continue;
      }
      const message = `共通部品の${label}「${name}」が、ほかの名前と重複しています。id か名前を変えてください`;
      collected.issues.push(issueIn(open, own.id, 'part.duplicate_name', `${path}/id`, message));
    }
  };
  addNames('formats', '書式');
  addNames('texts', '文言');
  const nested = inner.parts.map((part) => ({
    ...part,
    id: rename(part.id),
    parentId: part.parentId === undefined ? own.id : rename(part.parentId),
  }));
  collected.parts.push(own, ...nested);
  collected.issues.push(
    ...inner.issues.map((issue) => ({ ...issue, componentId: rename(issue.componentId) })),
  );
}

/** 共通部品の中身のいちばん外側に、使う場所の id・説明・位置・大きさ・表示の条件を付ける。 */
function placed(body: TreeNode, use: PartComponent): TreeNode {
  const own = Object.entries(use).filter(([key]) => KEYS_OF_USE.includes(key));
  return { ...body, ...Object.fromEntries(own) };
}

function issueIn(
  { file, rootPath }: OpenFile,
  componentId: string,
  code: IssueCode,
  path: string,
  message: string,
): PartIssue {
  const issue = { ...createError(code, path, message), componentId };
  return file === undefined
    ? issue
    : { ...issue, source: { file, path: `${BODY_PATH}${path.slice(rootPath.length)}` } };
}

/**
 * フォルダから相対パスをたどった先。どちらも上の階層（..）を含まないことは、形の検証で確かめてある。
 *
 * @example joinReference('parts', './address-v1.json') // 'parts/address-v1.json'
 */
function joinReference(directory: string, reference: string): string {
  const path = reference.replace(/^\.\//, '');
  return directory === '' ? path : `${directory}/${path}`;
}

/** 相対パスのフォルダの部分。直下のファイルなら空文字。 */
export function directoryOf(reference: string): string {
  const path = reference.replace(/^\.\//, '');
  const end = path.lastIndexOf('/');
  return end < 0 ? '' : path.slice(0, end);
}
