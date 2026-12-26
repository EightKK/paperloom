import { renderTraceSchema } from '@paperloom/core';
import type { VueWrapper } from '@vue/test-utils';
import { afterEach, describe, expect, it } from 'vitest';
import { collectRenderTrace } from '../src/index.js';
import { copy, flowDefinition, renderForm } from './helpers.js';

/** 流し込み型の表（table）の列に、行の値で選ぶ画像を描く（列の image）。 */

const COLUMN = '/body/children/1/columns/1';

let wrapper: VueWrapper | undefined;
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
});

/** 2列目に画像を描く帳票。 */
function figureDefinition(column: Record<string, unknown> = {}) {
  const definition = copy(flowDefinition) as Record<string, any>;
  definition.inputs.lists.lines.fields.figure = { type: 'string' };
  definition.body.children[1].columns[1] = {
    header: '図',
    field: 'figure',
    weight: 1,
    image: { heightMm: 46, fit: 'cover' },
    ...column,
  };
  return definition;
}

async function renderFigures(
  figures: readonly unknown[],
  column: Record<string, unknown> = {},
  resolveAsset: (path: string) => string | undefined = (path) => `/assets/${path}`,
) {
  const lines = figures.map((figure, index) => ({
    name: `手順${index + 1}`,
    amount: 1,
    ...(figure === undefined ? {} : { figure }),
  }));
  const rendered = await renderForm(
    figureDefinition(column),
    [{ values: { title: '手順' }, lists: { lines } }],
    resolveAsset,
  );
  wrapper = rendered;
  return rendered;
}

describe('表の列の画像（image）', () => {
  it('行の値のパスを resolveAsset で解決して、列の指定した高さと収め方で描く', async () => {
    const cells = (await renderFigures(['a.png', 'b.png'])).findAll('tbody td:nth-child(2)');
    expect(cells.map((cell) => cell.find('img').attributes('src'))).toEqual([
      '/assets/a.png',
      '/assets/b.png',
    ]);
    const box = cells[0]!.find(`[data-pl-path="${COLUMN}"]`).element as HTMLElement;
    expect([box.style.width, box.style.height]).toEqual(['', '46mm']);
    expect((cells[0]!.find('img').element as HTMLElement).style.objectFit).toBe('cover');
    expect(cells[0]!.text()).toBe('');
  });

  it('高さと収め方を省略すると、30mm の枠に全体を収める', async () => {
    const image = (await renderFigures(['a.png'], { image: {} })).find('.pl-image');
    expect((image.element as HTMLElement).style.height).toBe('30mm');
    expect((image.find('img').element as HTMLElement).style.objectFit).toBe('contain');
  });

  it('値が空の行と、値のない行には、枠も「画像なし」も描かない', async () => {
    const rendered = await renderFigures(['', undefined, null]);
    expect(rendered.findAll('tbody tr')).toHaveLength(3);
    expect(rendered.find('.pl-image').exists()).toBe(false);
    expect(rendered.findAll('tbody td:nth-child(2)').map((cell) => cell.text())).toEqual([
      '',
      '',
      '',
    ]);
    expect(rendered.emitted('rendered')?.at(-1)).toEqual([[]]);
  });

  it('書式と前後の文言・省略時の文言は使わない', async () => {
    const column = { prefix: '図', suffix: '枚', emptyText: 'なし', format: { type: 'text' } };
    const cells = (await renderFigures(['a.png', ''], column)).findAll('tbody td:nth-child(2)');
    expect(cells[0]!.find('img').attributes('src')).toBe('/assets/a.png');
    expect(cells.map((cell) => cell.text())).toEqual(['', '']);
  });

  it('下段（lower）は画像の下の行に文字で描く', async () => {
    const rendered = await renderFigures(['a.png'], { lower: { header: '手順', field: 'name' } });
    expect(rendered.findAll('tbody tr')).toHaveLength(2);
    expect(rendered.find('tbody tr:first-child img').exists()).toBe(true);
    expect(rendered.find('tbody tr:last-child').text()).toBe('手順1');
  });

  it('読めない画像は、列の場所を付けて render.asset_missing にする', async () => {
    const rendered = await renderFigures(['a.png', 'b.png'], {}, (path) =>
      path === 'b.png' ? undefined : `/assets/${path}`,
    );
    expect(rendered.findAll('.pl-image img')).toHaveLength(1);
    expect(rendered.findAll('.pl-placeholder')).toHaveLength(1);
    expect(rendered.emitted('rendered')?.at(-1)).toEqual([
      [
        expect.objectContaining({
          code: 'render.asset_missing',
          path: COLUMN,
          message: '画像「b.png」を読み込めません',
        }),
      ],
    ]);
  });
});

describe('表の列の画像の記録（collectRenderTrace）', () => {
  it('行ごとに、値と描かなかった理由を記録する。描いた文字は持たない', async () => {
    const rendered = await renderFigures(['a.png', '', 'c.png'], {}, (path) =>
      path === 'c.png' ? undefined : `/assets/${path}`,
    );
    const { definition, records } = rendered.props();
    const trace = renderTraceSchema.parse(
      collectRenderTrace(rendered.element as HTMLElement, {
        definition,
        records,
        includeValues: true,
      }),
    );
    const cells = trace.entries.filter(({ path }) => path === COLUMN);
    expect(
      cells.map(({ type, rowIndex, value, displayText, visible, hiddenReason }) => ({
        type,
        rowIndex,
        value,
        displayText,
        visible,
        hiddenReason,
      })),
    ).toEqual([
      { type: 'cell', rowIndex: 0, value: 'a.png', visible: true },
      { type: 'cell', rowIndex: 1, value: '', visible: false, hiddenReason: 'emptyValue' },
      { type: 'cell', rowIndex: 2, value: 'c.png', visible: false, hiddenReason: 'renderError' },
    ]);
  });
});
