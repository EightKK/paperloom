import { describe, expect, it } from 'vitest';
import {
  formatValue,
  generateSampleData,
  validateDefinition,
  validateRecords,
  type DateFormat,
} from '../src/index.js';
import { copy, fixedRowsDefinition, flowDefinition, labelDefinition } from './fixtures.js';

describe('generateSampleData の日付', () => {
  /** issuedOn を format で表示する text を足した定義から作った日付と、その表示。 */
  function sampleDateOf(...formats: DateFormat[]): { date: string; texts: string[] } {
    const input = copy(labelDefinition) as Record<string, any>;
    for (const format of formats) {
      input.body.children.push({
        type: 'text',
        field: 'issuedOn',
        format,
        xMm: 2,
        yMm: 32,
        widthMm: 60,
        heightMm: 5,
      });
    }
    const definition = validateDefinition(input);
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    const date = generateSampleData(definition.value).values?.issuedOn as string;
    return { date, texts: formats.map((format) => formatValue(date, { format })) };
  }

  it('書式がなければ 2026-09-30（英語の月名・曜日がいちばん長い日）', () => {
    expect(sampleDateOf().date).toBe('2026-09-30');
  });

  it.each([
    ['yyyy年M月d日', /^2026年1[0-2]月[1-3]\d日$/u],
    ['M/d', /^1[0-2]\/[1-3]\d$/u],
    ['M月d日（EEE）', /^1[0-2]月[1-3]\d日（.）$/u],
    ['yyyy/MM/dd', /^2026\/09\/30$/u],
  ])('数字の月（%s）は、2桁の月と日にする', (pattern, expected) => {
    expect(sampleDateOf({ type: 'date', pattern }).texts[0]).toMatch(expected);
  });

  it('英語の月名・曜日は、いちばん長い September・Wednesday にする', () => {
    expect(sampleDateOf({ type: 'date', pattern: 'd MMMM yyyy', locale: 'en' }).texts).toEqual([
      expect.stringMatching(/^[1-3]\d September 2026$/u),
    ]);
    expect(sampleDateOf({ type: 'date', pattern: 'EEEE, MMMM d', locale: 'en' }).texts[0]).toMatch(
      /^Wednesday, September [1-3]\d$/u,
    );
  });

  it('和暦は、元号の年が2桁になる日にする', () => {
    const { texts } = sampleDateOf({ type: 'date', pattern: 'yyyy年M月d日', calendar: 'japanese' });
    expect(texts[0]).toMatch(/^令和\d\d年1[0-2]月[1-3]\d日$/u);
  });

  it('同じ項目に書式が2つあれば、両方の長さの合計がいちばん長い日にする', () => {
    const { texts } = sampleDateOf(
      { type: 'date', pattern: 'M/d' },
      { type: 'date', pattern: 'MMMM', locale: 'en' },
    );
    // 12/3x と December（8文字）の 13文字は、9/30 と September（9文字）の 13文字と同じなので、先の候補（9/30）。
    // 10・11・12 月の名前は September より短く、2桁の月で1文字増えても合計は同じかそれ以下。
    expect(texts.join(' ').length).toBe(13 + 1);
  });

  it('日時は、いちばん長い日付に、桁がいちばん多い時刻（午後10時58分58秒）を付ける', () => {
    const input = copy(labelDefinition) as Record<string, any>;
    input.inputs.values.printedAt = { type: 'datetime' };
    input.body.children.push({
      type: 'text',
      field: 'printedAt',
      format: { type: 'date', pattern: 'M/d a h:mm:ss' },
      xMm: 2,
      yMm: 32,
      widthMm: 60,
      heightMm: 5,
    });
    const definition = validateDefinition(input);
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    const data = generateSampleData(definition.value);
    const value = data.values?.printedAt as string;
    expect(value).toMatch(/^2026-1[0-2]-[23]\dT22:58:58$/u);
    expect(formatValue(value, { format: { type: 'date', pattern: 'M/d a h:mm:ss' } })).toMatch(
      /^1[0-2]\/[23]\d 午後 10:58:58$/u,
    );
    const checked = validateRecords(definition.value, data);
    expect(checked.ok ? [] : checked.issues.map((issue) => issue.path)).not.toContain(
      '/values/printedAt',
    );
  });

  it('時刻は、桁がいちばん多い時刻（午後10時58分58秒）にする', () => {
    const input = copy(labelDefinition) as Record<string, any>;
    input.inputs.values.startsAt = { type: 'time' };
    input.body.children.push({
      type: 'text',
      field: 'startsAt',
      format: { type: 'date', pattern: 'a h:mm:ss' },
      xMm: 2,
      yMm: 32,
      widthMm: 60,
      heightMm: 5,
    });
    const definition = validateDefinition(input);
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    const data = generateSampleData(definition.value);
    const value = data.values?.startsAt as string;
    expect(value).toBe('22:58:58');
    expect(formatValue(value, { format: { type: 'date', pattern: 'a h:mm:ss' } })).toBe(
      '午後 10:58:58',
    );
    const checked = validateRecords(definition.value, data);
    expect(checked.ok ? [] : checked.issues.map((issue) => issue.path)).not.toContain(
      '/values/startsAt',
    );
  });

  it('表の列の書式（名前で参照した書式も）で、一覧の項目の日付を選ぶ', () => {
    const input = copy(flowDefinition) as Record<string, any>;
    input.formats = { shortDate: { type: 'date', pattern: 'M/d' } };
    input.inputs.lists.lines.fields.shippedOn = { type: 'date' };
    input.body.children[1].columns.push({
      header: '出荷日',
      field: 'shippedOn',
      weight: 1,
      format: 'shortDate',
    });
    const definition = validateDefinition(input);
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    const date = generateSampleData(definition.value).lists?.lines?.[0]?.shippedOn as string;
    expect(formatValue(date, { format: 'shortDate' }, input.formats)).toMatch(/^1[0-2]\/[1-3]\d$/u);
  });
});

describe('generateSampleData', () => {
  it('inputs の上限から、いちばん長い・大きい値を作る（バーコードの項目は基の印字データの値）', () => {
    const input = copy(labelDefinition) as Record<string, any>;
    input.inputs.values.name = { type: 'string', maxLength: 12 };
    input.inputs.values.quantity.max = 99999;
    input.body.children.push({
      type: 'text',
      field: 'name',
      xMm: 2,
      yMm: 32,
      widthMm: 60,
      heightMm: 5,
    });
    const definition = validateDefinition(input);
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    const data = generateSampleData(definition.value, { base: { values: { code: 'TAG-001' } } });
    expect(data.values).toEqual({
      code: 'TAG-001',
      quantity: 99999,
      issuedOn: '2026-09-30',
      name: '一二三四五六七八九十一二',
    });
    expect(validateRecords(definition.value, data).issues).toEqual([]);
  });

  it('fixedRows の一覧は、上限がなければ2ページと1行を作る', () => {
    const definition = validateDefinition(fixedRowsDefinition);
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    const data = generateSampleData(definition.value);
    expect(data.lists?.lines).toHaveLength(11);
    expect(data.lists?.lines?.[0]).toEqual({
      name: '一二三四五六七八九十一二三四五六七八九十',
      amount: 99999999,
    });
  });

  it.each([
    ['下限だけが既定の値（99,999,999）より大きい', { min: 1e11 }],
    ['上限だけが安全に扱える整数より大きい', { max: 1e20 }],
    ['下限も上限も安全に扱える整数の外にある', { min: -1e20, max: 1e20 }],
  ])('%sときも、範囲の中の安全に扱える整数を作る', (_, limits) => {
    const input = copy(labelDefinition) as Record<string, any>;
    input.inputs.values.quantity = { type: 'number', ...limits };
    const definition = validateDefinition(input);
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    const data = generateSampleData(definition.value, { base: { values: { code: 'TAG-001' } } });
    const quantity = data.values?.quantity;
    expect(Number.isSafeInteger(quantity)).toBe(true);
    expect(validateRecords(definition.value, data).issues).toEqual([]);
  });

  it('負の下限が上限より桁が多ければ、下限を使う', () => {
    const input = copy(labelDefinition) as Record<string, any>;
    input.inputs.values.quantity.min = -1000000;
    input.inputs.values.quantity.max = 100;
    const definition = validateDefinition(input);
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    expect(generateSampleData(definition.value).values?.quantity).toBe(-1000000);
  });
});
