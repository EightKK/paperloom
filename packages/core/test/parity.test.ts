import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import {
  findRepeatedCells,
  findRowStyle,
  planTableRows,
  formatValue,
  paginate,
  resolveFieldValue,
  validateDefinition,
  validateRecords,
  type Issue,
  type Row,
  type RowStyle,
  type TableComponent,
  type ValueFormat,
  type ValueTextOptions,
} from '../src/index.js';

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
  /** issues は「コード 場所 文」。文を比べない問題は「コード 場所」だけを書く。 */
  readonly cases: readonly { name: string; data: unknown; issues: string[] }[];
}

/** 「コード 場所 文」に文が書かれているか。 */
function hasMessage(expected: string): boolean {
  return expected.split(' ').length > 2;
}

/** 検証結果を、期待値と比べる文字列にする。期待値に文がなければ文を除く（期待値がない、余分な問題は文も載せる）。 */
function summariesFor(issues: readonly Issue[], expected: readonly string[]): string[] {
  return issues.map(({ code, path, message }, index) => {
    const reference = expected[index];
    return reference === undefined || hasMessage(reference)
      ? `${code} ${path} ${message}`
      : `${code} ${path}`;
  });
}

/** 期待値に文のない問題のコード。文を比べる問題で、文を書き忘れていないことを確かめる。 */
function codesWithoutMessage(parity: PrintDataParity): string[] {
  const issues = parity.cases.flatMap((item) => item.issues.filter((issue) => !hasMessage(issue)));
  return [...new Set(issues.map((issue) => issue.split(' ')[0] ?? ''))];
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
    rows: (string | string[] | null)[][];
    hidden: boolean[][];
  }[];
}

interface RowStyleParity {
  readonly rowStyles: readonly RowStyle[];
  readonly cases: readonly { name: string; row: Row; expected: number | null }[];
}

interface RowPlanParity {
  readonly cases: readonly {
    name: string;
    table: Pick<TableComponent, 'group' | 'rowBreaks'>;
    rows: readonly Row[];
    expected: readonly { hasHeader: boolean; rows: readonly string[] }[];
  }[];
}

describe('印字データの検証（Java と同じ結果）', () => {
  const parity = readParity<PrintDataParity>('print-data.json');
  const definition = validateDefinition(parity.definition);

  it.each(parity.cases)('$name', ({ data, issues }) => {
    if (!definition.ok) throw new Error('突き合わせ用の帳票定義が正しくありません');
    const result = validateRecords(definition.value, data);
    expect(summariesFor(result.issues, issues)).toEqual(issues);
  });
});

describe('印字データの検証の期待値', () => {
  it.each([
    ['print-data.json', ['data.invalid']],
    ['print-limits.json', []],
    // GS1 の値の理由は、core では bwip-js の英語の文なので比べない。
    ['print-content.json', ['data.barcode_invalid']],
  ])('%s で文を比べないのは、文を別々に作る誤りだけ', (name, codes) => {
    expect(codesWithoutMessage(readParity<PrintDataParity>(name))).toEqual(codes);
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
    expect(summariesFor(result.issues, issues)).toEqual(issues);
  });
});

describe('印字データの中身の検証（Java と同じ結果）', () => {
  const parity = readParity<PrintDataParity>('print-content.json');
  const definition = validateDefinition(parity.definition);

  it.each(parity.cases)('$name', ({ data, issues }) => {
    if (!definition.ok) throw new Error('突き合わせ用の帳票定義が正しくありません');
    const result = validateRecords(definition.value, data);
    expect(summariesFor(result.issues, issues)).toEqual(issues);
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

describe('表の行のグループと改ページの決まり（Java と同じ結果）', () => {
  const parity = readParity<RowPlanParity>('table-row-plan.json');

  it.each(parity.cases)('$name', ({ table, rows, expected }) => {
    const groups = planTableRows(table, rows).map(({ hasHeader, rows: planned }) => ({
      hasHeader,
      rows: planned.map(({ index, breakBefore, keepRules }) =>
        `${index} ${breakBefore} ${keepRules.join(',')}`.trim(),
      ),
    }));
    expect(groups).toEqual(expected);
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
