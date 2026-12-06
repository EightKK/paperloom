import { describe, expect, it } from 'vitest';
import { formSummaryOf } from '../src/forms/form-summary.js';

describe('formSummaryOf', () => {
  it('用紙の大きさ・ページの分け方・件数・面数を並べる', () => {
    const definition = {
      paper: { widthMm: 210, heightMm: 297, marginMm: 10 },
      pagination: { mode: 'flow' },
    } as const;
    expect(formSummaryOf(definition, 3, 2)).toBe('210×297mm · flow · 3件 · 2面');
  });
});
