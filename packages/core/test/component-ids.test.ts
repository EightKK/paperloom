import { describe, expect, it } from 'vitest';
import { lintDefinition } from '../src/tools/lint-definition.js';
import { formatIssueReport } from '../src/cli/format-issue-report.js';
import { validateDefinition, withComponentIds, type Issue } from '../src/index.js';

/** 検証そのものの結果は test/parity/definition-rules.json で Java と突き合わせる。ここでは場所の読み方と、検証以外の入口を確かめる。 */
const definition = {
  body: { children: [{ id: 'first' }, { id: 'table', columns: [{}] }, {}] },
};

function idAt(path: string, target: unknown = definition): string | undefined {
  const issue: Issue = { severity: 'error', code: 'schema.invalid', path, message: '' };
  return withComponentIds([issue], target)[0]?.componentId;
}

describe('withComponentIds', () => {
  it.each([
    ['部品そのもの', '/body/children/0', 'first'],
    ['部品の項目', '/body/children/0/fontPt', 'first'],
    ['表の列', '/body/children/1/columns/0/field', 'table'],
    ['id のない部品', '/body/children/2/field', undefined],
    ['ない部品', '/body/children/9/field', undefined],
    ['部品でない場所', '/paper/widthMm', undefined],
    ['印字データの場所', '/0/values/body', undefined],
    ['body に似た名前', '/bodyExtra', undefined],
  ])('%s', (_, path, expected) => {
    expect(idAt(path)).toBe(expected);
  });

  it.each([[null], ['文字列'], [{ body: 1 }], [{ body: { id: 1 } }], [{ body: { id: 'a\n' } }]])(
    '形の誤った定義では添えない（%j）',
    (target) => {
      expect(idAt('/body', target)).toBeUndefined();
    },
  );
});

describe('点検とコマンドの出力', () => {
  const result = validateDefinition({
    formatVersion: 1,
    id: 'lint',
    version: 1,
    title: '点検',
    paper: { widthMm: 50, heightMm: 30, marginMm: 0 },
    pagination: { mode: 'single' },
    inputs: {},
    body: {
      type: 'box',
      children: [
        {
          id: 'note',
          type: 'text',
          text: '注',
          xMm: 0,
          yMm: 0,
          widthMm: 9,
          heightMm: 5,
          fontPt: 4,
        },
      ],
    },
  });

  it('点検の警告にも部品の id を添え、場所の後に表示する', () => {
    const issues = result.ok ? lintDefinition(result.value) : [];
    expect(issues).toMatchObject([{ code: 'lint.small_font', componentId: 'note' }]);
    expect(formatIssueReport([{ file: 'a.json', issues }])).toContain('/fontPt（note）');
  });
});
