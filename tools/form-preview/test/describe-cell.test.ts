import { readFileSync } from 'node:fs';
import { validateDefinition } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { describeCell, parseCellKey } from '../src/inspect/describe-cell.js';
import { formatOverflow } from '../src/inspect/format.js';
import { positionLabelOf, type ItemPosition } from '../src/inspect/item-position.js';

function loadExample(file: string) {
  const url = new URL(`../../../samples/definitions/${file}`, import.meta.url);
  const result = validateDefinition(JSON.parse(readFileSync(url, 'utf8')));
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

describe('parseCellKey', () => {
  it.each([
    ['header-3', { kind: 'header', rowOnPage: undefined, columnIndex: 3, isLower: false }],
    ['cell-12-0', { kind: 'cell', rowOnPage: 12, columnIndex: 0, isLower: false }],
    ['cell-2-1-lower', { kind: 'cell', rowOnPage: 2, columnIndex: 1, isLower: true }],
    ['barcode-0-4', { kind: 'cell', rowOnPage: 0, columnIndex: 4, isLower: false }],
    ['group-7', { kind: 'groupHeader', rowOnPage: 7, columnIndex: 0, isLower: false }],
    [
      'header-group-1-2',
      { kind: 'headerGroup', rowOnPage: undefined, listIndex: 1, columnIndex: 2, isLower: false },
    ],
    [
      'merged-12-0-1',
      { kind: 'mergedCell', rowOnPage: 12, listIndex: 0, columnIndex: 1, isLower: false },
    ],
    ['empty', undefined],
  ])('%s を読む', (key, expected) => {
    expect(parseCellKey(key)).toEqual(expected);
  });
});

describe('describeCell', () => {
  const definition = loadExample('delivery-set-v1.json');
  const TABLE = '/body/children/11';
  const cell = { kind: 'cell', rowOnPage: 0, columnIndex: 1, isLower: false } as const;

  it('行のセルを、項目名と列の文字の設定で説明する', () => {
    expect(describeCell(definition, TABLE, cell)).toMatchObject({
      path: `${TABLE}/columns/1`,
      tablePath: TABLE,
      type: 'cell',
      content: { kind: 'field', reference: 'itemName', label: '品名', valueType: 'string' },
      textStyle: { fontPt: 8.5, fit: 'shrink' },
    });
  });

  it('グループの見出しを、値の項目名で説明する', () => {
    const list = loadExample('customer-sales-list-v1.json');
    const address = { kind: 'groupHeader', rowOnPage: 0, columnIndex: 0, isLower: false } as const;
    expect(describeCell(list, '/body/children/3', address)).toMatchObject({
      path: '/body/children/3/group/header',
      typeLabel: 'グループの見出し',
      content: { kind: 'field', reference: 'customerName', label: '得意先名' },
      textStyle: { fontPt: 9, bold: true },
    });
    expect(describeCell(definition, TABLE, address)).toBeUndefined();
  });

  it('まとめの見出しと、横に結合したセルを、それぞれの設定で説明する', () => {
    const spanned = structuredClone(definition) as Record<string, any>;
    Object.assign(spanned.body.children[11], {
      headerGroups: [[{ fromColumn: 1, toColumn: 2, header: '品目' }]],
      rowStyles: [
        {
          when: { field: 'itemName', equals: '計' },
          mergedCells: [{ fromColumn: 1, toColumn: 3, field: 'itemName', align: 'right' }],
        },
      ],
    });
    const result = validateDefinition(spanned);
    if (!result.ok) throw new Error(JSON.stringify(result.issues));
    const header = parseCellKey('header-group-0-0');
    const merged = parseCellKey('merged-4-0-0');
    if (header === undefined || merged === undefined) throw new Error('セルの名前を読めません');
    expect(describeCell(result.value, TABLE, header)).toMatchObject({
      path: `${TABLE}/headerGroups/0/0/header`,
      type: 'headerCell',
      content: { kind: 'text', text: '品目' },
    });
    expect(describeCell(result.value, TABLE, merged)).toMatchObject({
      path: `${TABLE}/rowStyles/0/mergedCells/0`,
      type: 'cell',
      content: { kind: 'field', reference: 'itemName', label: '品名' },
      textStyle: { align: 'right' },
    });
    expect(describeCell(result.value, TABLE, { ...merged, columnIndex: 1 })).toBeUndefined();
  });

  it('画像の列は、項目名で説明し、文字の設定を持たない', () => {
    const list = structuredClone(loadExample('customer-sales-list-v1.json')) as Record<string, any>;
    list.inputs.lists.lines.fields.figure = { type: 'string', label: '図' };
    list.body.children[3].columns[0] = { header: '図', field: 'figure', weight: 1, image: {} };
    const result = validateDefinition(list);
    if (!result.ok) throw new Error(JSON.stringify(result.issues));
    const summary = describeCell(result.value, '/body/children/3', { ...cell, columnIndex: 0 });
    expect(summary).toMatchObject({
      type: 'cell',
      content: { kind: 'field', reference: 'figure', label: '図' },
    });
    expect(summary?.textStyle).toBeUndefined();
  });

  it('見出しのセルは、見出しの文言で説明する', () => {
    const summary = describeCell(definition, TABLE, { ...cell, kind: 'header' });
    expect(summary).toMatchObject({
      path: `${TABLE}/columns/1/header`,
      type: 'headerCell',
      content: { kind: 'text', text: '品名' },
    });
  });

  it('表でない場所・ない列・下段のない列は undefined', () => {
    expect(describeCell(definition, '/body/children/0', cell)).toBeUndefined();
    expect(describeCell(definition, TABLE, { ...cell, columnIndex: 99 })).toBeUndefined();
    expect(describeCell(definition, TABLE, { ...cell, isLower: true })).toBeUndefined();
  });
});

describe('positionLabelOf', () => {
  const only: ItemPosition = {
    sheetNumber: 1,
    page: 1,
    recordNumber: 1,
    recordCount: 1,
    copy: undefined,
    slotIndex: undefined,
    rowIndex: undefined,
  };

  it('1件だけの印字データでは件を書かず、行は一覧の通し番号で書く', () => {
    const copy = { id: 'receipt', label: '受領書' };
    expect(positionLabelOf({ ...only, page: 2, copy, rowIndex: 11 })).toBe(
      '2ページ目・受領書・12行目',
    );
  });

  it('ラベル用紙では、件と面を書く', () => {
    const label = { ...only, recordNumber: 3, recordCount: 5, slotIndex: 2 };
    expect(positionLabelOf(label)).toBe('1ページ目・3件目・3番目の面');
  });

  it('改ページが印刷のときに決まる帳票では、ページを書かない', () => {
    expect(positionLabelOf({ ...only, page: null })).toBe('');
    expect(positionLabelOf({ ...only, page: null, recordCount: 2 })).toBe('1件目');
  });
});

describe('formatOverflow', () => {
  it('はみ出した向きだけを書く', () => {
    expect(formatOverflow({ width: 2.31, height: 0 })).toBe('横 2.3');
    expect(formatOverflow({ width: 1, height: 0.52 })).toBe('横 1.0 / 縦 0.5');
    expect(formatOverflow({ width: 3 })).toBe('横 3.0');
  });
});
