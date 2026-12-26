import { renderTraceSchema, type RenderTrace } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { collectRenderTrace } from '../src/index.js';
import {
  copy,
  fixedRowsDefinition,
  flowDefinition,
  labelDefinition,
  labelSheetDefinition,
  renderForm,
} from './helpers.js';

/**
 * 描画した帳票の記録（collectRenderTrace）。happy-dom は要素の大きさを計算しないので、位置と大きさは
 * 「測れない」（null）になる。実際の位置が Java と合うことは compare-renderers で確かめる。
 */
async function traceOf(
  definition: unknown,
  data: unknown,
  options: { labelSkip?: number; includeValues?: boolean } = { includeValues: true },
): Promise<RenderTrace> {
  const wrapper = await renderForm(definition, data, undefined, options.labelSkip);
  const props = wrapper.props();
  const trace = collectRenderTrace(wrapper.element as HTMLElement, {
    definition: props.definition,
    records: props.records,
    ...options,
  });
  wrapper.unmount();
  return renderTraceSchema.parse(trace);
}

const LABELS = [{ values: { code: 'A-1' } }, { values: { code: 'B-2' } }];
const rowsOf = (count: number) =>
  Array.from({ length: count }, (_, index) => ({ name: `品${index + 1}`, amount: index }));

describe('collectRenderTrace', () => {
  it('指定しなければ、印字データの値と描いた文字を記録しない', async () => {
    const trace = await traceOf(labelDefinition, LABELS, {});
    expect(trace.includesValues).toBe(false);
    expect(trace.entries.some((entry) => 'value' in entry || 'displayText' in entry)).toBe(false);
    expect(JSON.stringify(trace)).not.toContain('A-1');
    expect(trace.entries[1]?.sourceField).toBe('code');
  });

  it('件ごとに、値と描いた文字、バーコードにした値を記録する', async () => {
    const trace = await traceOf(labelDefinition, LABELS);
    const second = trace.entries.filter((entry) => entry.recordIndex === 1);
    expect(second.map(({ page, type, displayText }) => [page, type, displayText])).toEqual([
      [2, 'box', undefined],
      [2, 'text', 'B-2'],
      [2, 'barcode', 'B-2'],
      [2, 'line', undefined],
    ]);
    expect(trace.pageBreaks).toEqual([{ page: 2, recordIndex: 1, reason: 'record' }]);
  });

  it('大きさを測れない環境では、位置とはみ出しを 0 ではなく null にする', async () => {
    const trace = await traceOf(labelDefinition, LABELS);
    const text = trace.entries.find((entry) => entry.type === 'text');
    expect(text).toMatchObject({ boundsMm: null, fontPt: null, overflowMm: null });
  });

  it('描かなかった部品と、その中の部品を、理由を付けて記録する', async () => {
    const definition = copy(labelDefinition) as { body: { children: unknown[] } };
    definition.body.children = [
      {
        type: 'box',
        id: 'notice',
        xMm: 0,
        yMm: 0,
        widthMm: 40,
        heightMm: 10,
        when: { field: 'code', equals: 'B-2' },
        children: [
          { type: 'text', id: 'inner', text: '注意', xMm: 0, yMm: 0, widthMm: 9, heightMm: 5 },
        ],
      },
    ];
    const trace = await traceOf(definition, LABELS);
    const reasons = trace.entries
      .filter((entry) => entry.componentId !== undefined)
      .map(({ page, componentId, visible, hiddenReason }) => [
        page,
        componentId,
        visible,
        hiddenReason,
      ]);
    expect(reasons).toEqual([
      [1, 'notice', false, 'condition'],
      [1, 'inner', false, 'parentHidden'],
      [2, 'notice', true, undefined],
      [2, 'inner', true, undefined],
    ]);
  });

  it('改ページの後の行を、一覧全体の行の番号で選べる', async () => {
    const trace = await traceOf(fixedRowsDefinition, { lists: { lines: rowsOf(7) } });
    const seventh = trace.entries.filter((entry) => entry.rowIndex === 6);
    expect(seventh.map(({ page, path, displayText }) => [page, path, displayText])).toEqual([
      [2, '/body/children/1/columns/0', '品7'],
      [2, '/body/children/1/columns/1', '6'],
    ]);
    expect(trace.pageBreaks).toEqual([{ page: 2, recordIndex: 0, reason: 'rowsPerPage' }]);
  });

  it('hideRepeated で隠したセルを repeated として記録する', async () => {
    const definition = copy(fixedRowsDefinition);
    const table = definition.body.children[1] as { columns: Record<string, unknown>[] };
    Object.assign(table.columns[0] ?? {}, { hideRepeated: true });
    const rows = [
      { name: '鋼板', amount: 1 },
      { name: '鋼板', amount: 2 },
    ];
    const trace = await traceOf(definition, { lists: { lines: rows } });
    const names = trace.entries.filter((entry) => entry.path.endsWith('/columns/0'));
    expect(names.map(({ value, hiddenReason }) => [value, hiddenReason])).toEqual([
      ['鋼板', undefined],
      ['鋼板', 'repeated'],
    ]);
  });

  it('複写式の帳票を、部の id で選べる', async () => {
    const copies = [
      { id: 'customer', label: 'お客様控' },
      { id: 'office', label: '控' },
    ];
    const trace = await traceOf({ ...labelDefinition, copies }, LABELS);
    const texts = trace.entries.filter((entry) => entry.type === 'text' && entry.recordIndex === 0);
    expect(texts.map((entry) => entry.copyId).toSorted()).toEqual(['customer', 'office']);
    expect(trace.pageBreaks?.map((pageBreak) => pageBreak.reason)).toContain('copy');
  });

  it('ラベル用紙の面を、使用済みの面も数えた番号で記録する', async () => {
    const records = Array.from({ length: 11 }, (_, index) => ({ values: { code: `C${index}` } }));
    const trace = await traceOf(labelSheetDefinition, records, {
      labelSkip: 2,
      includeValues: true,
    });
    const texts = trace.entries.filter((entry) => entry.type === 'text');
    expect(texts[0]).toMatchObject({ page: 1, slotIndex: 2, displayText: 'C0' });
    expect(texts[10]).toMatchObject({ page: 2, slotIndex: 0, displayText: 'C10' });
    expect(trace.pageBreaks).toEqual([{ page: 2, recordIndex: 10, reason: 'sheetFull' }]);
  });

  it('flow の帳票では、ページと位置を null にし、値と文字は記録する', async () => {
    const trace = await traceOf(flowDefinition, {
      values: { title: '一覧' },
      lists: { lines: rowsOf(2) },
    });
    expect(trace).toMatchObject({ pageCount: null, pageBreaks: null });
    expect(trace.entries.every((entry) => entry.page === null && !entry.boundsMm)).toBe(true);
    const cells = trace.entries.filter((entry) => entry.type === 'cell');
    expect(cells.map((entry) => entry.displayText)).toEqual(['品1', '0', '品2', '1']);
    expect(trace.entries.at(-1)).toMatchObject({ type: 'pageNumber', visible: true });
  });

  it('描いた帳票と違う帳票を渡すと、取り違えた記録を作らずに失敗する', async () => {
    const wrapper = await renderForm(labelDefinition, LABELS);
    const { definition, records } = wrapper.props();
    const input = { definition, records: records.slice(0, 1) };
    expect(() => collectRenderTrace(wrapper.element as HTMLElement, input)).toThrow(/用紙/);
    wrapper.unmount();
  });
});
