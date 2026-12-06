import { describe, expect, it } from 'vitest';
import { validateDefinition } from '../src/index.js';
import { copy, fixedRowsDefinition, labelDefinition } from './fixtures.js';

describe('fit: wrapShrink の検証', () => {
  it('text と fixedTable の列に書ける', () => {
    const label = copy(labelDefinition) as Record<string, any>;
    Object.assign(label.body.children[0], { fit: 'wrapShrink', minFontPt: 6 });
    expect(validateDefinition(label).issues).toEqual([]);

    const slip = copy(fixedRowsDefinition) as Record<string, any>;
    slip.body.children[1].columns[0].fit = 'wrapShrink';
    expect(validateDefinition(slip).issues).toEqual([]);
  });
});
