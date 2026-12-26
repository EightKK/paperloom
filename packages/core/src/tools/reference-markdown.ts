import { buildJsonSchemas } from '../definition/json-schemas.js';

/**
 * 帳票定義の項目の一覧（Markdown）を、JSON Schema の説明から作る。
 * 項目の説明は zod スキーマの describe だけに書き、仕様書の表はここで生成する（ADR 0002）。
 * 生成した文書は docs/definition-reference.md に置き、AIに帳票定義を書かせるときにも渡せる。
 */

interface JsonSchema {
  readonly type?: string | readonly string[];
  readonly const?: unknown;
  readonly enum?: readonly unknown[];
  readonly $ref?: string;
  readonly description?: string;
  readonly properties?: Readonly<Record<string, JsonSchema>>;
  readonly required?: readonly string[];
  readonly items?: JsonSchema;
  readonly oneOf?: readonly JsonSchema[];
  readonly anyOf?: readonly JsonSchema[];
  readonly additionalProperties?: JsonSchema | boolean;
  readonly $defs?: Readonly<Record<string, JsonSchema>>;
}

interface Section {
  readonly heading: string;
  /** 最初に現れた場所（例：table.columns）。 */
  readonly path: string;
  readonly schema: JsonSchema;
}

type Resolve = (schema: JsonSchema) => JsonSchema;

/** 部品の一覧（componentSchema）の説明。部品の表を見分けるのに使う。 */
const COMPONENT_DESCRIPTION = '帳票の部品';

export function buildDefinitionReference(): string {
  const root = buildJsonSchemas()['form-definition.schema.json'] as JsonSchema;
  const resolve: Resolve = (schema) =>
    schema.$ref === undefined
      ? schema
      : (root.$defs?.[schema.$ref.replace('#/$defs/', '')] ?? schema);
  const sections = collectSections(root, resolve);
  return [
    '# 帳票定義の項目一覧',
    '',
    '> このファイルは `npm run schema` で生成します。手で編集しないでください。',
    '> 項目の説明を変えるときは、`packages/core/src/definition` の zod スキーマの describe を直します。',
    '',
    ...sections.flatMap((section) => renderSection(section, resolve)),
    ...renderSection(variantSection(), resolve),
    ...partSections().flatMap((section) => renderSection(section, resolve)),
  ].join('\n');
}

/** 派生定義（extends）は帳票定義と別のファイルなので、最後に1つの表として載せる。 */
function variantSection(): Section {
  const schema = buildJsonSchemas()['form-variant.schema.json'] as JsonSchema;
  return { heading: '派生定義（extends）', path: '', schema };
}

/** 共通部品のファイルの項目。中の部品（body）は、帳票定義と同じなので載せない。 */
function partSections(): Section[] {
  const schema = buildJsonSchemas()['form-part.schema.json'] as JsonSchema;
  const field = schema.properties?.fields?.additionalProperties;
  const heading = '共通部品のファイル';
  const file = { heading, path: '', schema };
  return typeof field === 'object'
    ? [file, { heading: `${heading}の fields`, path: 'fields', schema: field }]
    : [file];
}

/** 表にするオブジェクトを、浅い順に集める。同じ形のものは最初の1つだけにする。 */
function collectSections(root: JsonSchema, resolve: Resolve): Section[] {
  const sections: Section[] = [];
  const seen = new Set<string>();
  const queue: Section[] = [{ heading: '帳票定義', path: '', schema: root }];
  for (let section = queue.shift(); section !== undefined; section = queue.shift()) {
    const schema = resolve(section.schema);
    const key = JSON.stringify(schema);
    if (seen.has(key)) continue;
    seen.add(key);
    if (schema.properties !== undefined) {
      sections.push({ ...section, schema });
    }
    queue.push(...childSections(section, schema, resolve));
  }
  return sections;
}

function childSections(parent: Section, schema: JsonSchema, resolve: Resolve): Section[] {
  const variants = schema.oneOf ?? [];
  if (variants.length > 0) {
    return variants.map((variant) => {
      const discriminator = discriminatorOf(resolve(variant));
      // 部品はどこにでも置けるので、場所の代わりに部品の種類を起点にする。
      const path = parent.heading === '部品' ? discriminator : parent.path;
      return { heading: `${parent.heading}：${discriminator}`, path, schema: variant };
    });
  }
  return Object.entries(schema.properties ?? {}).flatMap(([name, property]) => {
    const target = innerSchema(property);
    const resolved = target === undefined ? undefined : resolve(target);
    if (target === undefined || resolved === undefined) return [];
    if (resolved.properties === undefined && resolved.oneOf === undefined) return [];
    const path = parent.path === '' ? name : `${parent.path}.${name}`;
    return [{ heading: headingOf(resolved, name), path, schema: target }];
  });
}

/** 配列の要素・任意のキーの値の中身を取り出す。 */
function innerSchema(schema: JsonSchema): JsonSchema | undefined {
  if (schema.items !== undefined) return schema.items;
  if (typeof schema.additionalProperties === 'object') return schema.additionalProperties;
  const isObject =
    schema.$ref !== undefined || schema.properties !== undefined || schema.oneOf !== undefined;
  return isObject ? schema : undefined;
}

/** 見出しは説明の最初の文にする（例：「用紙」「数値の書式」）。部品の一覧は「部品」。 */
function headingOf(schema: JsonSchema, name: string): string {
  if (schema.oneOf !== undefined && schema.description === COMPONENT_DESCRIPTION) return '部品';
  return firstSentenceOf(schema.description) ?? name;
}

/** 説明の最初の文。見出しや型の名前に使う（例：「値の書式」）。 */
function firstSentenceOf(description: string | undefined): string | undefined {
  const firstSentence = description?.split('。')[0];
  return firstSentence === undefined || firstSentence === '' ? undefined : firstSentence;
}

function discriminatorOf(variant: JsonSchema): string {
  const discriminator = variant.properties?.type ?? variant.properties?.mode;
  return String(discriminator?.const ?? '');
}

function renderSection(section: Section, resolve: Resolve): string[] {
  const { schema } = section;
  const rows = Object.entries(schema.properties ?? {}).map(([name, property]) => {
    const isRequired = schema.required?.includes(name) ?? false;
    const description = (property.description ?? resolve(property).description ?? '').replaceAll(
      '|',
      '\\|',
    );
    return `| \`${name}\` | ${typeOf(property, resolve)} | ${isRequired ? '必須' : ''} | ${description} |`;
  });
  return [
    `## ${section.heading}`,
    '',
    ...(schema.description === undefined ? [] : [schema.description, '']),
    ...(section.path === '' || section.heading.startsWith('部品：')
      ? []
      : [`使う場所の例：\`${section.path}\``, '']),
    '| 項目 | 型 | 必須 | 説明 |',
    '|---|---|---|---|',
    ...rows,
    '',
  ];
}

function typeOf(schema: JsonSchema, resolve: Resolve): string {
  if (schema.const !== undefined) return `\`${JSON.stringify(schema.const)}\``;
  if (schema.enum !== undefined)
    return schema.enum.map((value) => `\`${JSON.stringify(value)}\``).join(' / ');
  if (schema.items !== undefined) return `${typeOf(schema.items, resolve)} の配列`;
  if (typeof schema.additionalProperties === 'object')
    return `${typeOf(schema.additionalProperties, resolve)} の対応表`;
  const resolved = resolve(schema);
  if (Array.isArray(resolved.type)) {
    return resolved.type.map((name: string) => TYPE_NAMES[name] ?? name).join(' / ');
  }
  const primitiveTypes = primitiveUnionOf(resolved);
  if (primitiveTypes !== undefined) return primitiveTypes;
  if (resolved.oneOf !== undefined || resolved.anyOf !== undefined)
    return resolved.description === COMPONENT_DESCRIPTION
      ? '部品'
      : (firstSentenceOf(resolved.description) ?? '下の表を参照');
  if (resolved.properties !== undefined)
    return `${firstSentenceOf(resolved.description) ?? 'オブジェクト'}（下の表を参照）`;
  const typeName = typeof resolved.type === 'string' ? resolved.type : '';
  return TYPE_NAMES[typeName] ?? typeName;
}

/** 文字列・数値などの基本の型だけを並べた union なら、型の名前を「 / 」でつなぐ。 */
function primitiveUnionOf(schema: JsonSchema): string | undefined {
  const members = schema.anyOf ?? schema.oneOf;
  if (members === undefined || !members.every((member) => typeof member.type === 'string')) {
    return undefined;
  }
  return members
    .map((member) => TYPE_NAMES[String(member.type)] ?? String(member.type))
    .join(' / ');
}

const TYPE_NAMES: Readonly<Record<string, string>> = {
  null: 'null',
  string: '文字列',
  number: '数値',
  integer: '整数',
  boolean: '真偽値',
};
