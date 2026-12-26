import type { RenderTrace, TraceEntry } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { compareTraces } from '../../scripts/lib/compare-traces.mjs';

/** compare-renderers が、ブラウザと Java の描画の記録を突き合わせる規則。 */
const TEXT: TraceEntry = {
  path: '/body/children/0',
  type: 'text',
  componentId: 'total',
  page: 1,
  recordIndex: 0,
  visible: true,
  sourceField: 'total',
  value: 1200,
  displayText: '1,200',
  boundsMm: { x: 10, y: 20, width: 30, height: 5 },
  fontPt: 10,
  overflowMm: { width: 0, height: 0 },
};

function traceOf(entries: TraceEntry[], changes: Partial<RenderTrace> = {}): RenderTrace {
  return {
    traceVersion: 1,
    renderer: 'browser',
    formId: 'slip',
    formVersion: 1,
    jobIndex: 0,
    includesValues: true,
    pageCount: 1,
    pageBreaks: [],
    entries,
    ...changes,
  };
}

/** ブラウザの記録（TEXT）と、一部を変えた Java の記録を比べる。 */
function compareChanged(changes: Partial<TraceEntry>): string[] {
  return compareTraces(traceOf([TEXT]), traceOf([{ ...TEXT, ...changes }], { renderer: 'java' }));
}

describe('描画の記録の突き合わせ', () => {
  it('許す差の中の位置と、並び順の違いは一致とみなす', () => {
    expect(compareChanged({ boundsMm: { x: 10.2, y: 20, width: 30, height: 5 } })).toEqual([]);
    const other = { ...TEXT, path: '/body/children/1' };
    expect(compareTraces(traceOf([TEXT, other]), traceOf([other, TEXT]))).toEqual([]);
  });

  it.each<[string, Partial<TraceEntry>]>([
    ['displayText', { displayText: '1,201' }],
    ['value', { value: 1201 }],
    ['sourceField', { sourceField: 'subtotal' }],
    ['boundsMm', { boundsMm: { x: 10.3, y: 20, width: 30, height: 5 } }],
    // 左上は許す差の中でも、右端がずれている。
    ['boundsMm', { boundsMm: { x: 10.2, y: 20, width: 30.2, height: 5 } }],
    ['fontPt', { fontPt: 9.5 }],
    ['overflowMm', { overflowMm: { width: 1, height: 0 } }],
  ])('%s の違いを見つける', (name, changes) => {
    const problems = compareChanged(changes);
    expect(problems).toHaveLength(1);
    expect(problems[0]).toContain(`/body/children/0 total（1ページ・1件目）：${name} が違います`);
  });

  it('片方だけが描いていないことを見つける', () => {
    const { path, type, page, recordIndex, componentId } = TEXT;
    const hidden: TraceEntry = {
      ...{ path, type, page, recordIndex, componentId },
      visible: false,
      hiddenReason: 'condition',
    };
    const problems = compareTraces(traceOf([TEXT]), traceOf([hidden]));
    expect(problems.join('\n')).toContain('visible が違います');
  });

  it('ページや部が違うものと、数の違いを見つける', () => {
    expect(compareChanged({ page: 2 })).toHaveLength(2);
    expect(compareChanged({ copyId: 'office' })).toHaveLength(2);
    expect(compareTraces(traceOf([TEXT, TEXT]), traceOf([TEXT]))[0]).toContain('記録の数');
  });

  it('測れなかった位置を、一致ではなく判定不能として失敗にする', () => {
    expect(compareTraces(traceOf([{ ...TEXT, boundsMm: null }]), traceOf([TEXT]))).toEqual([
      '/body/children/0 total（1ページ・1件目）：boundsMm を測れなかったので、判定できません',
    ]);
  });

  it('改ページの違いを見つける', () => {
    const pageBreaks = [{ page: 2, recordIndex: 0, reason: 'rowsPerPage' as const }];
    expect(compareTraces(traceOf([TEXT]), traceOf([TEXT], { pageBreaks }))[0]).toContain(
      'pageBreaks が違います',
    );
  });

  it('flow の帳票では、ページと位置を比べず、Java の続きの記録を除いて文字を比べる', () => {
    const flow = { pageCount: null, pageBreaks: null };
    const browser = traceOf([{ ...TEXT, page: null, boundsMm: null }], flow);
    const continued: TraceEntry = { ...TEXT, page: 2, continued: true };
    expect(compareTraces(browser, traceOf([TEXT, continued], { pageCount: 2 }))).toEqual([]);
    const changed = traceOf([{ ...TEXT, displayText: '1' }], { pageCount: 2 });
    expect(compareTraces(browser, changed)).toHaveLength(1);
  });

  it('形の違う記録は、比べずに失敗にする', () => {
    const broken = { ...traceOf([TEXT]), traceVersion: 9 };
    expect(compareTraces(broken, traceOf([TEXT]))[0]).toContain('ブラウザの記録の形が違います');
  });
});
