import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import {
  findRepeatedCells,
  findRowStyle,
  formatValue,
  paginate,
  resolveFieldValue,
  validateDefinition,
  validateRecords,
  type Row,
  type RowStyle,
  type ValueFormat,
  type ValueTextOptions,
} from '../src/index.js';
import { issueSummaryOf } from './helpers.js';

/**
 * Java のライブラリ（packages/pdfbox）と同じ入力・同じ期待値で確かめる。入力と期待値はリポジトリ最上位の
 * test/parity に置き、Java のテストも同じファイルを読む。片方だけを直すと、もう片方のテストが失敗する。
 */
function readParity<T>(name: string): T {
  return JSON.parse(
    readFileSync(new URL(`../../../test/parity/${name}`, import.meta.url), 'utf8'),
  ) as T;
}

interface PrintDataParity {
  readonly definition: unknown;
  readonly cases: readonly { name: string; data: unknown; issues: string[] }[];
}

interface NumberFormatParity {
  readonly cases: readonly {
    value: string | number | boolean;
    format: ValueFormat;
    expected: string;
  }[];
}

interface DateFormatParity {
  readonly cases: readonly {
    value: string;
    format: ValueFormat;
    expected: string;
  }[];
}

interface AggregatesParity {
  readonly definition: unknown;
  readonly cases: readonly {
    name: string;
    data: unknown;
    references: string[];
    pages: unknown[][];
    textOptions: ValueTextOptions;
    formatted: string[][];
  }[];
}

interface HideRepeatedParity {
  readonly cases: readonly {
    name: string;
    hideRepeated: boolean[];
    rows: (string | string[])[][];
    hidden: boolean[][];
  }[];
}

interface RowStyleParity {
  readonly rowStyles: readonly RowStyle[];
  readonly cases: readonly { name: string; row: Row; expected: number | null }[];
}

describe('印字データの検証（Java と同じ結果）', () => {
  const parity = readParity<PrintDataParity>('print-data.json');
  const definition = validateDefinition(parity.definition);

  it.each(parity.cases)('$name', ({ data, issues }) => {
    if (!definition.ok) throw new Error('突き合わせ用の帳票定義が正しくありません');
    const result = validateRecords(definition.value, data);
    expect(issueSummaryOf(result.issues)).toEqual(issues);
  });
});

describe('印字データの上限・下限（Java と同じ結果）', () => {
  const parity = readParity<PrintDataParity>('print-limits.json');
  const definition = validateDefinition(parity.definition);

  it('突き合わせ用の帳票定義に問題がない', () => {
    expect(definition.issues).toEqual([]);
  });

  it.each(parity.cases)('$name', ({ data, issues }) => {
    if (!definition.ok) throw new Error('突き合わせ用の帳票定義が正しくありません');
    const result = validateRecords(definition.value, data);
    expect(issueSummaryOf(result.issues)).toEqual(issues);
  });
});

describe('印字データの中身の検証（Java と同じ結果）', () => {
  const parity = readParity<PrintDataParity>('print-content.json');
  const definition = validateDefinition(parity.definition);

  it.each(parity.cases)('$name', ({ data, issues }) => {
    if (!definition.ok) throw new Error('突き合わせ用の帳票定義が正しくありません');
    const result = validateRecords(definition.value, data);
    expect(issueSummaryOf(result.issues)).toEqual(issues);
  });
});

describe('数値の書式（Java と同じ結果）', () => {
  const parity = readParity<NumberFormatParity>('number-format.json');

  it.each(parity.cases)('$value → $expected', ({ value, format, expected }) => {
    expect(formatValue(value, { format })).toBe(expected);
  });
});

describe('日付の書式（Java と同じ結果）', () => {
  const parity = readParity<DateFormatParity>('date-format.json');

  it.each(parity.cases)('$value $format.pattern → $expected', ({ value, format, expected }) => {
    expect(formatValue(value, { format })).toBe(expected);
  });
});

describe('表の行の書式の選び方（Java と同じ結果）', () => {
  const parity = readParity<RowStyleParity>('row-style.json');

  it.each(parity.cases)('$name', ({ row, expected }) => {
    const style = findRowStyle(parity.rowStyles, row);
    expect(style === undefined ? null : parity.rowStyles.indexOf(style)).toBe(expected);
  });
});

describe('fixedRows のページ分けと集計（Java と同じ結果）', () => {
  const parity = readParity<AggregatesParity>('aggregates.json');
  const definition = validateDefinition(parity.definition);

  it('突き合わせ用の帳票定義に問題がない', () => {
    expect(definition.issues).toEqual([]);
  });

  it.each(parity.cases)('$name', ({ data, references, pages, textOptions, formatted }) => {
    if (!definition.ok) throw new Error('突き合わせ用の帳票定義が正しくありません');
    const records = validateRecords(definition.value, data);
    if (!records.ok) throw new Error('突き合わせ用の印字データが正しくありません');
    const values = paginate(definition.value, records.value).map((page) =>
      references.map((reference) => resolveFieldValue(reference, page.scope)),
    );
    expect(values).toEqual(pages);
    expect(values.map((page) => page.map((value) => formatValue(value, textOptions)))).toEqual(
      formatted,
    );
  });
});

describe('同じ値の省略（Java と同じ結果）', () => {
  const parity = readParity<HideRepeatedParity>('hide-repeated.json');

  it.each(parity.cases)('$name', ({ hideRepeated, rows, hidden }) => {
    expect(findRepeatedCells(hideRepeated, rows)).toEqual(hidden);
  });
});

describe('頁計・繰越・一覧の合計の範囲（Java と同じ結果）', () => {
  const parity = readParity<PrintDataParity>('sum-limits.json');
  const definition = validateDefinition(parity.definition);
  it.each(parity.cases)('$name', ({ data, issues }) => {
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    const result = validateRecords(definition.value, data);
    expect(result.issues.map((issue) => [issue.code, issue.path, issue.message].join(' '))).toEqual(
      issues,
    );
    expect(result.ok).toBe(issues.length === 0);
  });
});
