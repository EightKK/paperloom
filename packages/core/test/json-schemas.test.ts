import { readFile } from 'node:fs/promises';
import { describe, expect, it } from 'vitest';
import { z } from 'zod';
import { catalogSchema } from '../src/definition/catalog.js';
import { formDataSchema } from '../src/definition/form-data.js';
import { formDefinitionSchema } from '../src/definition/form-definition.js';
import { formVariantSchema } from '../src/definition/form-variant.js';
import { buildDefinitionReference, buildJsonSchemas } from '../src/index.js';

interface ObjectSchema {
  readonly $ref?: string;
  readonly properties?: Record<
    string,
    { readonly description?: string; readonly $ref?: string; readonly const?: string }
  >;
}

interface PropertySchema {
  readonly description?: string;
  readonly $ref?: string;
  readonly const?: unknown;
}

/**
 * JSON Schema の中の、説明（description）のない項目の場所をすべて集める。
 * 形を見分ける項目（type・mode の const）と、説明を持つ $defs を指す項目（$ref）は除く。
 */
function undocumentedPropertiesOf(node: unknown, path = ''): string[] {
  if (typeof node !== 'object' || node === null) return [];
  const properties = (node as { properties?: Record<string, PropertySchema> }).properties ?? {};
  const own = Object.entries(properties)
    .filter(
      ([, property]) =>
        property.description === undefined &&
        property.$ref === undefined &&
        property.const === undefined,
    )
    .map(([name]) => `${path}/properties/${name}`);
  const nested = Object.entries(node).flatMap(([key, child]) =>
    undocumentedPropertiesOf(child, `${path}/${key}`),
  );
  return [...own, ...nested];
}

/** JSON Schema の中の、src という名前の項目の pattern をすべて集める。 */
function srcPatternsOf(node: unknown): string[] {
  if (typeof node !== 'object' || node === null) return [];
  const own = (node as { properties?: { src?: { pattern?: string } } }).properties?.src?.pattern;
  const nested = Object.values(node).flatMap((child) => srcPatternsOf(child));
  return own === undefined ? nested : [own, ...nested];
}

describe('JSON Schema', () => {
  it.each(Object.entries(buildJsonSchemas()))(
    'schema/%s が最新である（npm run schema で再生成）',
    async (fileName, schema) => {
      const text = await readFile(new URL(`../../../schema/${fileName}`, import.meta.url), 'utf8');
      expect(JSON.parse(text)).toEqual(schema);
    },
  );

  it('docs/definition-reference.md が最新である（npm run schema で再生成）', async () => {
    const text = await readFile(
      new URL('../../../docs/definition-reference.md', import.meta.url),
      'utf8',
    );
    expect(text).toBe(`${buildDefinitionReference()}\n`);
  });

  it('正規表現にフラグを使わない（JSON Schema の pattern に写らず、Java の検証と結果が変わる）', () => {
    const flagged: string[] = [];
    for (const schema of [formDefinitionSchema, formVariantSchema, formDataSchema, catalogSchema]) {
      z.toJSONSchema(schema, {
        override: (context) => {
          const checks = ((context.zodSchema as any)._zod.def.checks ?? []) as {
            _zod: { def: { pattern?: RegExp } };
          }[];
          for (const check of checks) {
            const pattern = check._zod.def.pattern;
            if (pattern !== undefined && pattern.flags !== '') flagged.push(String(pattern));
          }
        },
      });
    }
    expect(flagged).toEqual([]);
  });

  it('画像の拡張子は大文字でも、JSON Schema の pattern（Java の検証）で受け付ける', () => {
    const patterns = srcPatternsOf(buildJsonSchemas()['form-definition.schema.json']);
    // 画像の部品（image）と下地（background）の2か所。
    expect(patterns).toHaveLength(2);
    for (const pattern of patterns) {
      for (const src of ['logo.png', 'logo.PNG', 'images/photo.JpEg', 'a.WEBP', 'b.Svg']) {
        expect(new RegExp(pattern).test(src)).toBe(true);
      }
      expect(new RegExp(pattern).test('logo.gif')).toBe(false);
    }
  });

  it.each(Object.entries(buildJsonSchemas()))(
    '%s のすべての項目と $defs に説明がある（開発標準 6章）',
    (_fileName, schema) => {
      const defs = (schema as { $defs?: Record<string, PropertySchema> }).$defs ?? {};
      const undocumentedDefs = Object.entries(defs)
        .filter(([, definition]) => definition.description === undefined)
        .map(([name]) => `/$defs/${name}`);
      expect([...undocumentedPropertiesOf(schema), ...undocumentedDefs]).toEqual([]);
    },
  );

  it('帳票定義の部品のすべての項目に説明がある（開発標準 6章）', () => {
    const schema = buildJsonSchemas()['form-definition.schema.json'] as {
      $defs: Record<string, ObjectSchema & { oneOf?: ObjectSchema[] }>;
    };
    const resolve = (part: ObjectSchema): ObjectSchema =>
      part.$ref === undefined ? part : schema.$defs[part.$ref.replace('#/$defs/', '')]!;
    const components = (schema.$defs.PaperloomComponent?.oneOf ?? []).map(resolve);
    const undocumented = components.flatMap((component) => {
      const properties = component.properties ?? {};
      const type = properties.type?.const ?? '?';
      return Object.entries(properties)
        .filter(
          ([name, property]) =>
            name !== 'type' && property.description === undefined && property.$ref === undefined,
        )
        .map(([name]) => `${type}.${name}`);
    });
    expect(components).toHaveLength(12);
    expect(undocumented).toEqual([]);
  });
});
