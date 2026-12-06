/**
 * テスト用の最小の帳票定義。各テストは structuredClone してから書き換える。
 * 形は検証前の値（unknown）として扱い、検証関数に渡す。
 */

export const labelDefinition = {
  formatVersion: 1,
  id: 'testLabel',
  version: 1,
  title: 'テストラベル',
  paper: { widthMm: 70, heightMm: 40, marginMm: 0 },
  pagination: { mode: 'single' },
  inputs: {
    values: {
      code: { type: 'string', label: 'コード', required: true },
      quantity: { type: 'number', label: '数量' },
      issuedOn: { type: 'date' },
    },
  },
  body: {
    type: 'box',
    children: [
      { type: 'text', field: 'code', xMm: 2, yMm: 2, widthMm: 40, heightMm: 5 },
      {
        type: 'barcode',
        symbology: 'code128',
        field: 'code',
        xMm: 2,
        yMm: 10,
        widthMm: 50,
        heightMm: 10,
      },
      { type: 'line', xMm: 0, yMm: 30, toXMm: 70, toYMm: 30 },
    ],
  },
};

export const flowDefinition = {
  formatVersion: 1,
  id: 'testFlow',
  version: 1,
  title: 'テスト一覧',
  paper: { widthMm: 210, heightMm: 297, marginMm: 12 },
  pagination: { mode: 'flow', pageNumber: { position: 'bottom-right' } },
  inputs: {
    values: { title: { type: 'string' } },
    lists: {
      lines: { fields: { name: { type: 'string' }, amount: { type: 'number' } } },
    },
  },
  body: {
    type: 'stack',
    gapMm: 2,
    children: [
      { type: 'text', field: 'title', fontPt: 16 },
      {
        type: 'table',
        source: 'lines',
        columns: [
          { header: '品名', field: 'name', weight: 3 },
          { header: '金額', field: 'amount', weight: 1, format: { type: 'number' } },
        ],
      },
      { type: 'text', field: '$list.lines.sum.amount' },
    ],
  },
};

export const fixedRowsDefinition = {
  formatVersion: 1,
  id: 'testSlip',
  version: 1,
  title: 'テスト伝票',
  paper: { widthMm: 210, heightMm: 148, marginMm: 10 },
  pagination: { mode: 'fixedRows', list: 'lines', rowsPerPage: 5 },
  inputs: {
    lists: {
      lines: { fields: { name: { type: 'string' }, amount: { type: 'number' } } },
    },
  },
  body: {
    type: 'box',
    children: [
      { type: 'text', field: '$page.number', xMm: 0, yMm: 0, widthMm: 20, heightMm: 5 },
      {
        type: 'fixedTable',
        source: 'lines',
        xMm: 0,
        yMm: 10,
        rowHeightMm: 8,
        columns: [
          { header: '品名', field: 'name', widthMm: 100 },
          { header: '金額', field: 'amount', widthMm: 40 },
        ],
      },
      { type: 'text', field: '$page.sum.amount', xMm: 100, yMm: 60, widthMm: 40, heightMm: 6 },
      {
        type: 'text',
        field: '$page.carriedSum.amount',
        xMm: 100,
        yMm: 68,
        widthMm: 40,
        heightMm: 6,
      },
    ],
  },
};

/** 書き換えてよい複製を返す。 */
export function copy<T>(value: T): T {
  return structuredClone(value);
}

/** labelDefinition を A4 12面（2列×6行、70×40mm）のラベル用紙に並べる帳票。 */
export const labelSheetDefinition = {
  ...labelDefinition,
  id: 'testLabelSheet',
  paper: { widthMm: 210, heightMm: 297, marginMm: 0 },
  pagination: {
    mode: 'labelSheet',
    columns: 2,
    rows: 6,
    labelWidthMm: 70,
    labelHeightMm: 40,
    pitchXMm: 80,
    pitchYMm: 42,
    offsetXMm: 25,
    offsetYMm: 22,
  },
};
