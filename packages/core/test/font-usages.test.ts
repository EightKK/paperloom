import { describe, expect, it } from 'vitest';
import { fontUsagesOf, validateDefinition, type FormDefinition } from '../src/index.js';
import { copy, labelDefinition } from './fixtures.js';

function definitionOf(patch: Record<string, unknown>): FormDefinition {
  const result = validateDefinition({ ...copy(labelDefinition), ...patch });
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

describe('fontUsagesOf', () => {
  it('帳票全体の書体と、部品の書体を書いた場所を返す', () => {
    const definition = copy(labelDefinition) as Record<string, any>;
    definition.body.children[0].font = 'mincho';
    expect(fontUsagesOf(definitionOf({ font: 'gothic', body: definition.body }))).toEqual([
      { font: 'gothic', path: '/font' },
      { font: 'mincho', path: '/body/children/0/font' },
    ]);
  });

  it('透かしの書体も数える（読み込まれていなければ render.font_unavailable を出すため）', () => {
    expect(fontUsagesOf(definitionOf({ watermark: { text: '再発行', font: 'rounded' } }))).toEqual([
      { font: 'rounded', path: '/watermark/font' },
    ]);
  });

  it('同じ書体は最初の場所だけを返す', () => {
    expect(
      fontUsagesOf(definitionOf({ font: 'mincho', watermark: { text: '控', font: 'mincho' } })),
    ).toEqual([{ font: 'mincho', path: '/font' }]);
  });
});
