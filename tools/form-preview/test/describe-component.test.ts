import { readFileSync } from 'node:fs';
import { validateDefinition, type FormDefinition } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { describeComponent } from '../src/inspect/describe-component.js';
import {
  contentNameOf,
  isLabelAlwaysShown,
  overlayKindOf,
  overlayLabelOf,
} from '../src/inspect/overlay-label.js';
import { referenceLabelOf } from '../src/inspect/reference-label.js';

function loadExample(file: string): FormDefinition {
  const url = new URL(`../../../samples/definitions/${file}`, import.meta.url);
  const result = validateDefinition(JSON.parse(readFileSync(url, 'utf8')));
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

const itemLabel = loadExample('item-label-v1.json');

const definition: FormDefinition = {
  ...itemLabel,
  inputs: {
    values: { deliveryNo: { type: 'string', label: '納品番号' }, plain: { type: 'number' } },
    lists: {
      lines: {
        label: '明細',
        fields: { amount: { type: 'number', label: '金額' }, code: { type: 'string' } },
      },
    },
  },
  texts: { honorific: '御中' },
};

describe('referenceLabelOf', () => {
  it.each([
    ['deliveryNo', '納品番号', 'string'],
    ['plain', 'plain', 'number'],
    ['$list.lines.count', '明細の行数', 'number'],
    ['$list.lines.sum.amount', '金額の合計（明細）', 'number'],
    ['$page.sum.amount', '金額の頁計', 'number'],
    ['$page.carriedSum.code', 'codeの繰越', 'number'],
    ['$page.number', 'ページ番号', 'number'],
    ['$copy.label', '部の表示名', 'string'],
    ['$text.honorific', '文言 honorific', 'string'],
    ['$unknown', '$unknown', undefined],
  ])('%s は「%s」', (reference, label, valueType) => {
    expect(referenceLabelOf(reference, definition)).toEqual({ label, valueType });
  });
});

describe('describeComponent', () => {
  it('差し込む値の文字の部品を、項目名と文字の設定で説明する', () => {
    const summary = describeComponent(itemLabel, '/body/children/3');
    expect(summary).toMatchObject({
      type: 'text',
      typeLabel: '文字',
      content: { kind: 'field', reference: 'itemCode', label: '品目コード', valueType: 'string' },
      textStyle: { font: 'gothic', isFontSpecified: false, fontPt: 11, bold: true, fit: 'shrink' },
      geometry: { xMm: 17, yMm: 10, widthMm: 49.5, heightMm: 5 },
    });
  });

  it('縮小の下限は文字の大きさを超えない（描画と同じく、縮めて大きくはしない）', () => {
    const small: FormDefinition = {
      ...itemLabel,
      body: {
        type: 'box',
        children: [
          {
            type: 'text',
            field: 'itemCode',
            fontPt: 4.5,
            fit: 'shrink',
            xMm: 0,
            yMm: 0,
            widthMm: 20,
            heightMm: 3,
          },
          {
            type: 'text',
            field: 'itemCode',
            fontPt: 6,
            minFontPt: 20,
            fit: 'shrink',
            xMm: 0,
            yMm: 5,
            widthMm: 20,
            heightMm: 3,
          },
        ],
      },
    } as FormDefinition;
    expect(describeComponent(small, '/body/children/0')?.textStyle?.minFontPt).toBe(4.5);
    expect(describeComponent(small, '/body/children/1')?.textStyle?.minFontPt).toBe(6);
    const fixedTable: FormDefinition = {
      ...itemLabel,
      body: {
        type: 'box',
        children: [
          {
            type: 'fixedTable',
            source: 'lines',
            fontPt: 4,
            xMm: 0,
            yMm: 0,
            rowHeightMm: 4,
            columns: [{ header: '品名', field: 'code', widthMm: 40 }],
          },
        ],
      },
    } as FormDefinition;
    expect(describeComponent(fixedTable, '/body/children/0')?.textStyle?.minFontPt).toBe(4);
  });

  it('固定行数の表の列は、セルの高さ（下段のある列は行の高さの半分）とセルの行の高さを持つ', () => {
    const fixedTable = {
      ...itemLabel,
      body: {
        type: 'box',
        children: [
          {
            type: 'fixedTable',
            source: 'lines',
            xMm: 0,
            yMm: 0,
            rowHeightMm: 8,
            columns: [
              { header: '品名', field: 'code', widthMm: 40, fit: 'wrapShrink' },
              {
                header: 'コード',
                field: 'code',
                widthMm: 20,
                lower: { header: '金額', field: 'amount' },
              },
            ],
          },
        ],
      },
    } as FormDefinition;
    const summary = describeComponent(fixedTable, '/body/children/0');
    expect(summary?.columns.map((column) => [column.cellHeightMm, column.fit])).toEqual([
      [8, 'wrapShrink'],
      [4, 'shrink'],
    ]);
    // 描画（paperloom.css の .pl-cell__content）と同じ、セルの行の高さ。
    expect(summary?.textStyle?.lineHeight).toBe(1.15);
  });

  it('固定の文言の部品', () => {
    const summary = describeComponent(itemLabel, '/body/children/0');
    expect(summary?.content).toEqual({ kind: 'text', text: '現品票' });
    expect(summary && overlayKindOf(summary)).toBe('fixed');
  });

  it('印字データの値で選ぶ画像は、差し込む値と同じく項目名で説明する', () => {
    const withPhoto: FormDefinition = {
      ...itemLabel,
      inputs: { values: { photo: { type: 'string', label: '写真' } } },
      body: {
        type: 'box',
        children: [{ type: 'image', field: 'photo', xMm: 0, yMm: 0, widthMm: 20, heightMm: 20 }],
      },
    };
    expect(describeComponent(withPhoto, '/body/children/0')?.content).toEqual({
      kind: 'field',
      reference: 'photo',
      label: '写真',
      valueType: 'string',
    });
  });

  it('入れ物は子の部品を除いた定義を持つ', () => {
    const summary = describeComponent(itemLabel, '/body');
    expect(summary?.type).toBe('box');
    expect(summary?.json).not.toHaveProperty('children');
    expect(summary && overlayKindOf(summary)).toBe('container');
  });

  it('部品でない場所は undefined', () => {
    expect(describeComponent(itemLabel, '/inputs')).toBeUndefined();
    expect(describeComponent(itemLabel, '/body/children/999')).toBeUndefined();
  });

  it('表は列ごとに見出し・項目名・幅を持つ', () => {
    const table: FormDefinition = {
      ...definition,
      pagination: { mode: 'flow' },
      body: {
        type: 'stack',
        children: [
          {
            type: 'table',
            source: 'lines',
            font: 'pgothic',
            columns: [
              { header: '金額', field: 'amount', weight: 2 },
              {
                header: '$text.honorific',
                field: 'code',
                weight: 1,
                barcode: { symbology: 'code128' },
              },
              { header: '図', field: 'figure', weight: 1, image: {} },
            ],
          },
        ],
      },
    };
    const summary = describeComponent(table, '/body/children/0');
    expect(summary?.textStyle).toMatchObject({ font: 'pgothic', isFontSpecified: true, fontPt: 9 });
    expect(summary?.columns).toEqual([
      {
        header: '金額',
        field: 'amount',
        label: '金額',
        width: '比率 2',
        fit: 'wrap',
        barcode: undefined,
        isImage: false,
      },
      {
        header: '御中',
        field: 'code',
        label: 'code',
        width: '比率 1',
        fit: 'wrap',
        barcode: 'code128',
        isImage: false,
      },
      {
        header: '図',
        field: 'figure',
        label: 'figure',
        width: '比率 1',
        fit: 'wrap',
        barcode: undefined,
        isImage: true,
      },
    ]);
  });
});

describe('overlayLabelOf', () => {
  it('札に項目名と入る文字数の目安を出す', () => {
    const summary = describeComponent(itemLabel, '/body/children/3');
    if (summary === undefined) throw new Error('部品がありません');
    const capacity = { fullPerLine: 13, halfPerLine: 26, lines: 1 };
    expect(overlayLabelOf(summary, capacity, true)).toBe('品目コード 全13字');
    expect(overlayLabelOf(summary, capacity, false)).toBe('品目コード');
  });

  it('長い固定の文言は縮めて出す', () => {
    const summary = describeComponent(
      {
        ...itemLabel,
        body: {
          type: 'box',
          children: [
            {
              type: 'text',
              text: '一二三四五六七八九十',
              xMm: 0,
              yMm: 0,
              widthMm: 10,
              heightMm: 5,
            },
          ],
        },
      },
      '/body/children/0',
    );
    expect(summary && contentNameOf(summary)).toBe('「一二三四五六七八…」');
  });
});

describe('isLabelAlwaysShown', () => {
  it('札をいつも出すのは差し込む値（文字・バーコード）だけ', () => {
    expect(isLabelAlwaysShown('field')).toBe(true);
    expect(isLabelAlwaysShown('barcode')).toBe(true);
    expect(isLabelAlwaysShown('fixed')).toBe(false);
    expect(isLabelAlwaysShown('image')).toBe(false);
    expect(isLabelAlwaysShown('table')).toBe(false);
  });
});
