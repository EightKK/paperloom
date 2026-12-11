import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import * as prettier from 'prettier';
import { describe, expect, it } from 'vitest';
import {
  generateJavaRecord,
  generateTypeScriptTypes,
  validateDefinition,
  validateRecords,
  type FormDefinition,
} from '../src/index.js';
import type { DeliveryNoteData } from './generated/delivery-note-data.js';
import { copy, labelDefinition } from './fixtures.js';
import { validDefinitionOf } from './helpers.js';

/**
 * 印字データの型の生成。作り直したものが、置いてある型（test/generated と Java のテストの generated）と
 * 同じであることを確かめ、置いてある型でコンパイルと検証が通ることで、生成した型が正しいことを確かめる。
 */

const root = new URL('../../../', import.meta.url);
const tsFixture = new URL('packages/core/test/generated/delivery-note-data.ts', root);
const javaFixture = new URL(
  'packages/pdfbox/src/test/java/dev/paperloom/pdf/generated/DeliveryNoteData.java',
  root,
);
/** 名前の重なりを集めた帳票定義（JAVA_NAMES_DEFINITION）から作った record。Java のテストがコンパイルして使う。 */
const javaNamesFixture = new URL(
  'packages/pdfbox/src/test/java/dev/paperloom/pdf/generated/FormData.java',
  root,
);

/**
 * Java で使えない名前（予約語・record の部品に使えない toString など）と、生成する名前と重なる名前を集めた帳票定義。
 * 名前は英字で始まれば何でも書けるので、検証に通る定義からは、いつもコンパイルできる型を作る。
 */
const JAVA_NAMES_DEFINITION = {
  formatVersion: 1,
  // 型の名前は FormData になり、Paperloom の FormData と同じ名前になる。
  id: 'form',
  version: 1,
  title: '名前の重なり',
  paper: { widthMm: 100, heightMm: 50, marginMm: 5 },
  pagination: { mode: 'flow' },
  inputs: {
    values: {
      toString: { type: 'string' },
      hashCode: { type: 'number' },
      class: { type: 'string' },
      class_: { type: 'string' },
      valueMap: { type: 'string' },
      wait: { type: 'date' },
    },
    lists: {
      values: { fields: { getClass: { type: 'string' } } },
      toFormData: { fields: { x: { type: 'string' } } },
      item: { fields: { a: { type: 'string' } } },
      Item: { fields: { b: { type: 'number' } } },
      valueMap: { fields: { c: { type: 'string' } } },
    },
  },
  body: { type: 'stack', children: [] },
};

function loadDeliveryNote(): FormDefinition {
  const url = new URL('examples/business-app/forms/definitions/delivery-note-v1.json', root);
  return validDefinitionOf(JSON.parse(readFileSync(url, 'utf8')));
}

describe('印字データの型の生成', () => {
  const definition = loadDeliveryNote();

  it('TypeScript の型が、置いてある型と同じ（npm run generate-types で作り直す）', async () => {
    const file = fileURLToPath(tsFixture);
    const options = await prettier.resolveConfig(file);
    const formatted = await prettier.format(generateTypeScriptTypes(definition), {
      ...options,
      filepath: file,
    });
    expect(formatted).toBe(readFileSync(tsFixture, 'utf8'));
  });

  it('Java の record が、置いてある型と同じ（Java のテストがコンパイルして使う）', () => {
    const java = generateJavaRecord(definition, { packageName: 'dev.paperloom.pdf.generated' });
    expect(java).toBe(readFileSync(javaFixture, 'utf8'));
  });

  it('生成した型に合う値は、印字データの検証に通る', () => {
    const data: DeliveryNoteData = {
      values: {
        customerName: '東和自動車工業 株式会社',
        companyName: '株式会社 三ツ星精工',
        deliveryNo: 'DN-261204-072',
        deliveryDate: '2026-12-04',
        note: null,
      },
      lists: { lines: [{ itemCode: 'NTC-10K-3435', quantity: 1250 }] },
    };
    expect(validateRecords(definition, data).issues).toEqual([]);
  });

  it('Java で使えない名前や重なる名前があっても、コンパイルできる record を作る（Java のテストがコンパイルする）', () => {
    const result = validateDefinition(JAVA_NAMES_DEFINITION);
    if (!result.ok) throw new Error(JSON.stringify(result.issues));
    const java = generateJavaRecord(result.value, { packageName: 'dev.paperloom.pdf.generated' });
    expect(java).toBe(readFileSync(javaNamesFixture, 'utf8'));
  });

  it('record の部品に使えない名前（Object のメソッドの名前）は、後ろに _ を付ける', () => {
    const result = validateDefinition(JAVA_NAMES_DEFINITION);
    if (!result.ok) throw new Error(JSON.stringify(result.issues));
    const java = generateJavaRecord(result.value, { packageName: 'example' });
    expect(java).toContain('String toString_, Number hashCode_, String class_, String class__');
    expect(java).toContain('LocalDate wait_');
    expect(java).toContain('put(valueMap, "toString", values.toString_());');
    expect(java).toContain('put(valueMap, "class_", values.class__());');
  });

  it('一覧の名前が values・toFormData でも、record の部品の名前が重ならない', () => {
    const result = validateDefinition(JAVA_NAMES_DEFINITION);
    if (!result.ok) throw new Error(JSON.stringify(result.issues));
    const java = generateJavaRecord(result.value, { packageName: 'example' });
    expect(java).toContain(
      'public record FormData(Values values, List<ValuesRow> values_, List<ToFormDataRow> toFormData_, List<ItemRow> item, List<ItemRow_> Item, List<ValueMapRow> valueMap)',
    );
    expect(java).toContain('listMap.put("values", this.values_ == null');
  });

  it('先頭の大文字・小文字だけが違う一覧も、TypeScript の別の型にする', () => {
    const result = validateDefinition(JAVA_NAMES_DEFINITION);
    if (!result.ok) throw new Error(JSON.stringify(result.issues));
    const ts = generateTypeScriptTypes(result.value);
    expect(ts).toContain('readonly item?: readonly FormItemRow[];');
    expect(ts).toContain('readonly Item?: readonly FormItemRow_[];');
    expect(ts).toContain('export interface FormItemRow {');
    expect(ts).toContain('export interface FormItemRow_ {');
  });

  it('日時の項目は、TypeScript では文字列、Java では LocalDateTime（秒までの文字列にして渡す）', () => {
    const input = copy(labelDefinition) as Record<string, any>;
    input.inputs.values.printedAt = { type: 'datetime', label: '印刷日時' };
    const result = validateDefinition(input);
    if (!result.ok) throw new Error(JSON.stringify(result.issues));
    const ts = generateTypeScriptTypes(result.value);
    expect(ts).toContain('/** 印刷日時・YYYY-MM-DDTHH:mm[:ss] */');
    expect(ts).toContain('readonly printedAt?: string | null;');
    const java = generateJavaRecord(result.value, { packageName: 'example' });
    expect(java).toContain('LocalDateTime printedAt');
    expect(java).toContain(
      'map.put(key, dateTime.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString());',
    );
  });

  it('時刻の項目は、TypeScript では文字列、Java では LocalTime（秒までの文字列にして渡す）', () => {
    const input = copy(labelDefinition) as Record<string, any>;
    input.inputs.values.startsAt = { type: 'time', label: '開始時刻' };
    const result = validateDefinition(input);
    if (!result.ok) throw new Error(JSON.stringify(result.issues));
    const ts = generateTypeScriptTypes(result.value);
    expect(ts).toContain('/** 開始時刻・HH:mm[:ss] */');
    expect(ts).toContain('readonly startsAt?: string | null;');
    const java = generateJavaRecord(result.value, { packageName: 'example' });
    expect(java).toContain('LocalTime startsAt');
    expect(java).toContain(
      'map.put(key, time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString());',
    );
  });

  it('Java の予約語と重なる項目名は、後ろに _ を付ける', () => {
    const input = copy(labelDefinition) as Record<string, any>;
    input.inputs.values.class = { type: 'string' };
    const result = validateDefinition(input);
    if (!result.ok) throw new Error(JSON.stringify(result.issues));
    const java = generateJavaRecord(result.value, { packageName: 'example' });
    expect(java).toContain('String class_');
    expect(java).toContain('put(valueMap, "class", values.class_());');
  });
});
