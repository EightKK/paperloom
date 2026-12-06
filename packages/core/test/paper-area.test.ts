import { describe, expect, it } from 'vitest';
import { validateDefinition } from '../src/index.js';
import {
  copy,
  fixedRowsDefinition,
  flowDefinition,
  labelDefinition,
  labelSheetDefinition,
} from './fixtures.js';
import { issueSummaryOf } from './helpers.js';

function summary(definition: unknown): string[] {
  return issueSummaryOf(validateDefinition(definition).issues);
}

describe('用紙の描ける領域（余白の内側）', () => {
  it('余白が用紙の高さの半分を超える flow の帳票は、marginMm の誤りにする', () => {
    // 以前は問題なしと判定され、Java の描画がページを無限に作ろうとしてメモリを使い果たした。
    const definition = copy(flowDefinition) as Record<string, any>;
    definition.paper = { widthMm: 100, heightMm: 50, marginMm: 30 };
    expect(summary(definition)).toEqual(['layout.out_of_bounds /paper/marginMm']);
  });

  it.each([
    ['single', labelDefinition],
    ['flow', flowDefinition],
    ['fixedRows', fixedRowsDefinition],
    ['labelSheet', labelSheetDefinition],
  ])('%s の帳票でも、描ける領域がなければ marginMm の誤り1件だけを知らせる', (_mode, base) => {
    // 部品・body・ラベルの並びのはみ出しは、描ける領域がないことの言い換えなので重ねて出さない。
    const definition = copy(base) as Record<string, any>;
    definition.paper = { ...definition.paper, marginMm: definition.paper.widthMm / 2 + 1 };
    expect(summary(definition)).toEqual(['layout.out_of_bounds /paper/marginMm']);
  });

  it('描ける領域の幅か高さがちょうど 0 でも誤りにする', () => {
    const definition = copy(flowDefinition) as Record<string, any>;
    definition.paper = { widthMm: 100, heightMm: 50, marginMm: 25 };
    expect(summary(definition)).toEqual(['layout.out_of_bounds /paper/marginMm']);
  });

  it('描ける領域が少しでも残れば、余白の誤りにしない', () => {
    const definition = copy(flowDefinition) as Record<string, any>;
    definition.paper = { widthMm: 100, heightMm: 50, marginMm: 24.9 };
    expect(summary(definition)).toEqual([]);
  });
});

describe('body の box の大きさ', () => {
  /** 部品を置かない、大きさだけを確かめる帳票。 */
  function emptyLabel(paper: object, body: object): Record<string, any> {
    const definition = copy(labelDefinition) as Record<string, any>;
    definition.paper = paper;
    definition.body = { type: 'box', children: [], ...body };
    return definition;
  }

  it('小数の計算誤差だけ描ける領域より大きいときは、はみ出しにしない', () => {
    // 30.4 - 3.3 * 2 は 23.799999999999997 になる。
    const definition = emptyLabel(
      { widthMm: 30.4, heightMm: 40, marginMm: 3.3 },
      { widthMm: 23.8 },
    );
    expect(summary(definition)).toEqual([]);
  });

  it('はみ出しのメッセージの寸法は、小数の誤差を丸めて書く', () => {
    const definition = emptyLabel({ widthMm: 30.4, heightMm: 40, marginMm: 3.3 }, { widthMm: 25 });
    const [issue] = validateDefinition(definition).issues;
    expect(issue).toMatchObject({ code: 'layout.out_of_bounds', path: '/body' });
    expect(issue?.message).toContain('（23.8×33.4mm）');
  });
});
