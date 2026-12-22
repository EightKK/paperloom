import { describe, expect, it } from 'vitest';
import { formatValue } from '../src/index.js';

describe('formatValue', () => {
  it('数値を3桁区切りにし、前後の文言を付ける', () => {
    expect(formatValue(1250, { format: { type: 'number' }, suffix: ' 個' })).toBe('1,250 個');
  });

  it('小数の桁数をそろえる', () => {
    expect(formatValue(0.1 + 0.2, { format: { type: 'number', fractionDigits: 2 } })).toBe('0.30');
  });

  it('区切りなしにできる', () => {
    expect(formatValue(123456, { format: { type: 'number', grouping: false } })).toBe('123456');
  });

  it('空の値には emptyText を返し、前後の文言を付けない', () => {
    expect(formatValue(null, { prefix: '¥', emptyText: '—' })).toBe('—');
    expect(formatValue('', { suffix: ' 個' })).toBe('');
    expect(formatValue(undefined)).toBe('');
  });

  it('日付を指定の形にする', () => {
    const format = { type: 'date', pattern: 'yyyy年M月d日' } as const;
    expect(formatValue('2026-12-04', { format })).toBe('2026年12月4日');
    expect(formatValue('2026-01-05', { format: { type: 'date', pattern: 'yy/MM/dd' } })).toBe(
      '26/01/05',
    );
  });

  it('和暦にできる', () => {
    const format = { type: 'date', pattern: 'yyyy年M月d日', calendar: 'japanese' } as const;
    expect(formatValue('2026-12-04', { format })).toBe('令和8年12月4日');
  });

  it('書式に合わない値はそのまま文字にする', () => {
    expect(formatValue('ABC', { format: { type: 'number' } })).toBe('ABC');
    expect(formatValue('2026/12/04', { format: { type: 'date', pattern: 'yyyy' } })).toBe(
      '2026/12/04',
    );
  });
});

describe('formatValue の追加の書式', () => {
  it('負の数の表し方を選べる', () => {
    const format = (negative: 'minus' | 'triangle' | 'blackTriangle' | 'parentheses') =>
      formatValue(-1250, { format: { type: 'number', negative } });
    expect([
      format('minus'),
      format('triangle'),
      format('blackTriangle'),
      format('parentheses'),
    ]).toEqual(['-1,250', '△1,250', '▲1,250', '(1,250)']);
  });

  it('丸めて 0 になる負の数には符号を付けない', () => {
    expect(
      formatValue(-0.001, { format: { type: 'number', fractionDigits: 0, negative: 'triangle' } }),
    ).toBe('0');
  });

  it('数値の整数部を 0 で埋める', () => {
    expect(
      formatValue(123, { format: { type: 'number', minIntegerDigits: 5, grouping: false } }),
    ).toBe('00123');
  });

  it('文字を指定の桁数にそろえる', () => {
    expect(formatValue('123', { format: { type: 'text', padStart: { length: 8 } } })).toBe(
      '00000123',
    );
    expect(formatValue(42, { format: { type: 'text', padStart: { length: 4, char: ' ' } } })).toBe(
      '  42',
    );
    expect(formatValue('123456789', { format: { type: 'text', padStart: { length: 4 } } })).toBe(
      '123456789',
    );
  });

  it('コード値を表示名に変える', () => {
    const format = {
      type: 'map',
      entries: { '1': '出荷済', '2': '保留' },
      fallback: '不明',
    } as const;
    expect(formatValue(1, { format })).toBe('出荷済');
    expect(formatValue('2', { format })).toBe('保留');
    expect(formatValue('9', { format })).toBe('不明');
    expect(formatValue('9', { format: { type: 'map', entries: {} } })).toBe('9');
  });

  it('名前で参照した書式を、帳票定義の formats から使う', () => {
    const formats = {
      date: { type: 'date', pattern: 'yyyy-MM-dd' },
      quantity: { type: 'number', grouping: false },
    } as const;
    expect(formatValue('2026-12-04', { format: 'date' }, formats)).toBe('2026-12-04');
    expect(formatValue(10000, { format: 'quantity', suffix: ' 個' }, formats)).toBe('10000 個');
    expect(formatValue(10000, { format: 'missing' }, formats)).toBe('10000');
  });
});

describe('日付の月の名前と曜日', () => {
  const format = (pattern: string, locale?: 'ja' | 'en') =>
    formatValue('2026-12-04', {
      format: { type: 'date', pattern, ...(locale === undefined ? {} : { locale }) },
    });

  it('英語の月の名前と曜日', () => {
    expect(format('MMM d, yyyy', 'en')).toBe('Dec 4, 2026');
    expect(format('d MMMM yyyy', 'en')).toBe('4 December 2026');
    expect(format('EEEE, MMMM dd', 'en')).toBe('Friday, December 04');
    expect(format('EEE', 'en')).toBe('Fri');
  });

  it('日本語の曜日。locale を省略すると ja', () => {
    expect(format('M月d日（EEE）')).toBe('12月4日（金）');
    expect(format('EEEE')).toBe('金曜日');
    expect(format('MMM')).toBe('12月');
  });
});

describe('長い値の書式', () => {
  it('長い数字の列に数字でない文字が続いても、長さに比例する時間で終わる', () => {
    // 以前は桁の数の2乗の時間がかかり、4万文字で6秒ほど止まった。
    const value = `${'1'.repeat(40_000)}x`;
    const startedAt = performance.now();
    expect(formatValue(value, { format: { type: 'number' } })).toBe(value);
    expect(performance.now() - startedAt).toBeLessThan(1000);
  });
});
