import { validateDefinition, type RenderTrace } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { compareChanges, type RenderedForm } from '../src/index.js';

/** 帳票定義どうしの比べ方のうち、表の列に入れ子で書く指定。描画の記録は空にして、定義の違いだけを比べる。 */
function renderedWithImage(image: Record<string, unknown>): RenderedForm {
  const result = validateDefinition({
    formatVersion: 1,
    id: 'steps',
    version: 1,
    title: '作業手順',
    paper: { widthMm: 210, heightMm: 297, marginMm: 10 },
    pagination: { mode: 'flow' },
    inputs: { lists: { lines: { fields: { figure: { type: 'string' } } } } },
    body: {
      type: 'stack',
      children: [
        {
          type: 'table',
          source: 'lines',
          columns: [{ header: '図', field: 'figure', weight: 1, image }],
        },
      ],
    },
  });
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  const trace: RenderTrace = {
    traceVersion: 1,
    renderer: 'java',
    formId: 'steps',
    formVersion: 1,
    jobIndex: 0,
    includesValues: true,
    pageCount: 1,
    pageBreaks: [],
    entries: [],
  };
  return { definition: result.value, traces: [trace] };
}

describe('表の列の指定の比較', () => {
  it('列の画像の指定の変更を、列の参照元（source）の違いとして知らせる', () => {
    const { findings } = compareChanges(renderedWithImage({}), renderedWithImage({ heightMm: 46 }));
    expect(findings.map(({ path, attribute }) => `${path} ${attribute}`)).toEqual([
      '/body/children/0/columns/0 source',
    ]);
  });
});
