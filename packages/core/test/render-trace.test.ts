import { describe, expect, it } from 'vitest';
import { renderTraceSchema } from '../src/index.js';

/** 描画の記録の形式（schema/render-trace.schema.json の元）。 */
const TRACE = {
  traceVersion: 1,
  renderer: 'browser',
  formId: 'itemLabel',
  formVersion: 1,
  jobIndex: 0,
  includesValues: false,
  pageCount: 1,
  pageBreaks: [],
  entries: [
    {
      path: '/body',
      type: 'box',
      page: 1,
      recordIndex: 0,
      visible: true,
      boundsMm: { x: 0, y: 0, width: 70, height: 40 },
    },
  ],
};

describe('描画の記録の形式', () => {
  it('位置を測れなかったこと（null）を、0 と区別して書ける', () => {
    const entries = [{ ...TRACE.entries[0], page: null, boundsMm: null }];
    const trace = { ...TRACE, pageCount: null, pageBreaks: null, entries };
    expect(renderTraceSchema.parse(trace)).toEqual(trace);
  });

  it('知らない版と、知らない項目を受け付けない', () => {
    expect(renderTraceSchema.safeParse(TRACE).success).toBe(true);
    expect(renderTraceSchema.safeParse({ ...TRACE, traceVersion: 2 }).success).toBe(false);
    const entries = [{ ...TRACE.entries[0], customerName: '東都機材' }];
    expect(renderTraceSchema.safeParse({ ...TRACE, entries }).success).toBe(false);
  });
});
